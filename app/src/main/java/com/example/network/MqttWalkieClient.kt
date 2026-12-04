package com.example.network

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class BrokerEndpoint(
    val host: String,
    val port: Int,
    val useTls: Boolean,
    val label: String
)

enum class BrokerConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

data class MqttMessage(
    val topic: String,
    val payload: ByteArray
)

/**
 * Lightweight, zero-dependency MQTT 3.1.1 TCP/TLS client optimized for real-time
 * low-latency walkie-talkie voice streaming across public internet networks.
 */
class MqttWalkieClient(
    private val clientId: String
) {
    companion object {
        private const val TAG = "MqttWalkieClient"
        private const val KEEP_ALIVE_SEC = 25
        private const val PING_INTERVAL_MS = 15_000L
        private const val CONNECT_TIMEOUT_MS = 8_000

        val DEFAULT_BROKERS = listOf(
            BrokerEndpoint("broker.hivemq.com", 8883, useTls = true, label = "HiveMQ TLS"),
            BrokerEndpoint("broker.hivemq.com", 1883, useTls = false, label = "HiveMQ TCP"),
            BrokerEndpoint("broker.emqx.io", 8883, useTls = true, label = "EMQX TLS"),
            BrokerEndpoint("broker.emqx.io", 1883, useTls = false, label = "EMQX TCP")
        )
    }

    private val _connectionState = MutableStateFlow(BrokerConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BrokerConnectionState> = _connectionState.asStateFlow()

    private val _activeBrokerLabel = MutableStateFlow("")
    val activeBrokerLabel: StateFlow<String> = _activeBrokerLabel.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<MqttMessage>(extraBufferCapacity = 128)
    val incomingMessages: SharedFlow<MqttMessage> = _incomingMessages.asSharedFlow()

    private val writeMutex = Mutex()
    private val packetIdCounter = AtomicInteger(1)

    @Volatile
    private var socket: Socket? = null
    @Volatile
    private var outputStream: OutputStream? = null

    private var connectionJob: Job? = null
    private var keepAliveJob: Job? = null
    private val subscribedTopics = LinkedHashSet<String>()
    private var willTopic: String? = null
    private var willPayload: ByteArray? = null
    private var willRetain: Boolean = false

    fun setLastWill(topic: String?, payload: ByteArray?, retain: Boolean = false) {
        willTopic = topic
        willPayload = payload
        willRetain = retain
    }

    fun start(scope: CoroutineScope) {
        if (connectionJob?.isActive == true) return
        connectionJob = scope.launch(Dispatchers.IO) {
            var retryDelayMs = 1000L
            while (isActive) {
                var connectedAny = false
                for (endpoint in DEFAULT_BROKERS) {
                    if (!isActive) break
                    try {
                        _connectionState.value = BrokerConnectionState.CONNECTING
                        _activeBrokerLabel.value = endpoint.label
                        connectAndListen(endpoint, scope)
                        connectedAny = true
                        retryDelayMs = 1000L
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Broker ${endpoint.label} disconnected: ${e.message}")
                        closeSocketQuietly()
                    }
                }
                _connectionState.value = BrokerConnectionState.DISCONNECTED
                if (!isActive) break
                delay(if (connectedAny) 1000L else retryDelayMs)
                retryDelayMs = (retryDelayMs * 2).coerceAtMost(10_000L)
            }
        }
    }

    suspend fun reconnectNow(scope: CoroutineScope) {
        stop()
        start(scope)
    }

    fun stop() {
        connectionJob?.cancel()
        connectionJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null
        closeSocketQuietly()
        _connectionState.value = BrokerConnectionState.DISCONNECTED
    }

    private suspend fun connectAndListen(endpoint: BrokerEndpoint, scope: CoroutineScope) {
        val sock = openSocket(endpoint)
        socket = sock
        val input = sock.getInputStream()
        val out = sock.getOutputStream()
        outputStream = out

        val connectPacket = buildConnectPacket(
            clientId = clientId,
            willTopic = willTopic,
            willPayload = willPayload,
            willRetain = willRetain
        )
        writeMutex.withLock {
            out.write(connectPacket)
            out.flush()
        }

        // Expect CONNACK (type 0x20)
        val firstHeader = input.read()
        if (firstHeader == -1) throw EOFException("Broker closed before CONNACK")
        val remainingLen = readRemainingLength(input)
        val body = readExactBytes(input, remainingLen)
        if ((firstHeader and 0xF0) != 0x20 || body.size < 2 || body[1].toInt() != 0) {
            val code = if (body.size >= 2) body[1].toInt() else -1
            throw IllegalStateException("MQTT CONNACK rejected with code=$code")
        }

        _connectionState.value = BrokerConnectionState.CONNECTED
        Log.i(TAG, "Connected to ${endpoint.label}")

        // Re-subscribe all active filters
        val filters = synchronized(subscribedTopics) { subscribedTopics.toList() }
        if (filters.isNotEmpty()) {
            sendSubscribePacket(filters)
        }

        keepAliveJob?.cancel()
        keepAliveJob = scope.launch(Dispatchers.IO) {
            while (isActive && socket != null) {
                delay(PING_INTERVAL_MS)
                try {
                    writeMutex.withLock {
                        outputStream?.apply {
                            write(byteArrayOf(0xC0.toByte(), 0x00))
                            flush()
                        }
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }

        // Read loop
        while (scope.isActive) {
            val headerByte = input.read()
            if (headerByte == -1) throw EOFException("Broker stream ended")
            val remLen = readRemainingLength(input)
            val packetBody = readExactBytes(input, remLen)
            val packetType = headerByte and 0xF0

            if (packetType == 0x30) {
                // PUBLISH
                if (packetBody.size < 2) continue
                val topicLen = ((packetBody[0].toInt() and 0xFF) shl 8) or (packetBody[1].toInt() and 0xFF)
                if (2 + topicLen > packetBody.size) continue
                val topic = String(packetBody, 2, topicLen, Charsets.UTF_8)
                val qos = (headerByte shr 1) and 0x03
                var offset = 2 + topicLen
                if (qos > 0) {
                    if (offset + 2 > packetBody.size) continue
                    val pidHi = packetBody[offset]
                    val pidLo = packetBody[offset + 1]
                    offset += 2
                    if (qos == 1) {
                        // Send PUBACK
                        scope.launch(Dispatchers.IO) {
                            writeMutex.withLock {
                                runCatching {
                                    outputStream?.apply {
                                        write(byteArrayOf(0x40, 0x02, pidHi, pidLo))
                                        flush()
                                    }
                                }
                            }
                        }
                    }
                }
                val payload = packetBody.copyOfRange(offset, packetBody.size)
                _incomingMessages.tryEmit(MqttMessage(topic = topic, payload = payload))
            }
        }
    }

    suspend fun subscribe(topicFilter: String) {
        synchronized(subscribedTopics) {
            subscribedTopics.add(topicFilter)
        }
        if (_connectionState.value == BrokerConnectionState.CONNECTED) {
            try {
                sendSubscribePacket(listOf(topicFilter))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Subscribe failed for $topicFilter: ${e.message}")
            }
        }
    }

    suspend fun unsubscribe(topicFilter: String) {
        synchronized(subscribedTopics) {
            subscribedTopics.remove(topicFilter)
        }
        if (_connectionState.value == BrokerConnectionState.CONNECTED) {
            try {
                sendUnsubscribePacket(listOf(topicFilter))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unsubscribe failed for $topicFilter: ${e.message}")
            }
        }
    }

    suspend fun publish(topic: String, payload: ByteArray, retained: Boolean = false): Boolean {
        if (_connectionState.value != BrokerConnectionState.CONNECTED) return false
        return withContext(Dispatchers.IO) {
            try {
                val packet = buildPublishPacket(topic, payload, retained)
                writeMutex.withLock {
                    val out = outputStream ?: return@withContext false
                    out.write(packet)
                    out.flush()
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Publish failed: ${e.message}")
                false
            }
        }
    }

    private suspend fun sendSubscribePacket(filters: List<String>) {
        if (filters.isEmpty()) return
        withContext(Dispatchers.IO) {
            val packetId = nextPacketId()
            val body = ByteArrayOutputStream()
            body.write((packetId shr 8) and 0xFF)
            body.write(packetId and 0xFF)
            for (filter in filters) {
                writeUtf8(body, filter)
                body.write(0x00) // QoS 0
            }
            val frame = wrapPacket(0x82.toByte(), body.toByteArray())
            writeMutex.withLock {
                outputStream?.apply {
                    write(frame)
                    flush()
                }
            }
        }
    }

    private suspend fun sendUnsubscribePacket(filters: List<String>) {
        if (filters.isEmpty()) return
        withContext(Dispatchers.IO) {
            val packetId = nextPacketId()
            val body = ByteArrayOutputStream()
            body.write((packetId shr 8) and 0xFF)
            body.write(packetId and 0xFF)
            for (filter in filters) {
                writeUtf8(body, filter)
            }
            val frame = wrapPacket(0xA2.toByte(), body.toByteArray())
            writeMutex.withLock {
                outputStream?.apply {
                    write(frame)
                    flush()
                }
            }
        }
    }

    private fun nextPacketId(): Int {
        val next = packetIdCounter.getAndIncrement()
        return ((next - 1) % 65534) + 1
    }

    private fun openSocket(endpoint: BrokerEndpoint): Socket {
        return if (endpoint.useTls) {
            val raw = Socket()
            raw.connect(InetSocketAddress(endpoint.host, endpoint.port), CONNECT_TIMEOUT_MS)
            raw.tcpNoDelay = true
            raw.soTimeout = (KEEP_ALIVE_SEC + 20) * 1000
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(raw, endpoint.host, endpoint.port, true) as SSLSocket
            ssl.startHandshake()
            ssl
        } else {
            Socket().apply {
                connect(InetSocketAddress(endpoint.host, endpoint.port), CONNECT_TIMEOUT_MS)
                tcpNoDelay = true
                soTimeout = (KEEP_ALIVE_SEC + 20) * 1000
            }
        }
    }

    private fun closeSocketQuietly() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        try {
            outputStream?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        outputStream = null
        socket = null
    }

    private fun buildConnectPacket(
        clientId: String,
        willTopic: String?,
        willPayload: ByteArray?,
        willRetain: Boolean
    ): ByteArray {
        val body = ByteArrayOutputStream()
        // Protocol Name "MQTT" + Level 4 (3.1.1)
        writeUtf8(body, "MQTT")
        body.write(0x04)

        val resolvedWillTopic = willTopic?.takeIf { it.isNotBlank() }
        val hasWill = resolvedWillTopic != null && willPayload != null
        val willFlag = if (hasWill) 0x04 else 0x00
        val willRetainFlag = if (hasWill && willRetain) 0x20 else 0x00
        val flags = 0x02 or willFlag or willRetainFlag // Clean Session + Will
        body.write(flags)

        // Keep Alive
        body.write((KEEP_ALIVE_SEC shr 8) and 0xFF)
        body.write(KEEP_ALIVE_SEC and 0xFF)

        // Payload: ClientId (+ Will Topic & Message)
        writeUtf8(body, clientId)
        if (resolvedWillTopic != null && willPayload != null) {
            writeUtf8(body, resolvedWillTopic)
            body.write((willPayload.size shr 8) and 0xFF)
            body.write(willPayload.size and 0xFF)
            body.write(willPayload)
        }

        return wrapPacket(0x10.toByte(), body.toByteArray())
    }

    private fun buildPublishPacket(topic: String, payload: ByteArray, retained: Boolean): ByteArray {
        val body = ByteArrayOutputStream(topic.length + 2 + payload.size)
        writeUtf8(body, topic)
        body.write(payload)
        val header = if (retained) 0x31.toByte() else 0x30.toByte()
        return wrapPacket(header, body.toByteArray())
    }

    private fun wrapPacket(headerByte: Byte, body: ByteArray): ByteArray {
        val remLenBytes = encodeRemainingLength(body.size)
        return ByteArray(1 + remLenBytes.size + body.size).apply {
            this[0] = headerByte
            System.arraycopy(remLenBytes, 0, this, 1, remLenBytes.size)
            System.arraycopy(body, 0, this, 1 + remLenBytes.size, body.size)
        }
    }

    private fun writeUtf8(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.write((bytes.size shr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun encodeRemainingLength(length: Int): ByteArray {
        val out = ByteArrayOutputStream(4)
        var x = length
        do {
            var encodedByte = x % 128
            x /= 128
            if (x > 0) {
                encodedByte = encodedByte or 0x80
            }
            out.write(encodedByte)
        } while (x > 0)
        return out.toByteArray()
    }

    private fun readRemainingLength(input: InputStream): Int {
        var multiplier = 1
        var value = 0
        var count = 0
        do {
            val encodedByte = input.read()
            if (encodedByte == -1) throw EOFException("Unexpected EOF reading length")
            value += (encodedByte and 0x7F) * multiplier
            if (count++ > 4) throw IllegalStateException("Malformed MQTT remaining length")
            multiplier *= 128
        } while ((encodedByte and 0x80) != 0)
        return value
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val buffer = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buffer, offset, count - offset)
            if (read == -1) throw EOFException("Unexpected EOF reading payload")
            offset += read
        }
        return buffer
    }
}
