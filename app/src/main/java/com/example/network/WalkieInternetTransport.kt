package com.example.network

import com.example.data.ChannelMember
import com.example.data.IncomingAudioChunk
import com.example.data.PublicGroupSummary
import com.example.data.SavedGroup
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class PttFloorEvent(
    val senderId: String,
    val callsign: String,
    val txId: String,
    val acquired: Boolean
)

/**
 * Coordinates direct internet walkie-talkie groups over MQTT:
 * - Retained encrypted group metadata (/info) and persistent member roster (/presence/+)
 * - Public group directory (walkienet/v1/directory/+)
 * - Real-time PTT floor signaling and AES-256-GCM encrypted binary audio streaming
 */
class WalkieInternetTransport(
    private val clientId: String
) {
    companion object {
        private const val DIRECTORY_PREFIX = "walkienet/v1/directory"
    }

    private val mqtt = MqttWalkieClient(clientId = clientId)

    val connectionState: StateFlow<BrokerConnectionState> = mqtt.connectionState
    val activeBrokerLabel: StateFlow<String> = mqtt.activeBrokerLabel

    private val _groupMembers = MutableStateFlow<List<ChannelMember>>(emptyList())
    val groupMembers: StateFlow<List<ChannelMember>> = _groupMembers.asStateFlow()

    private val _publicGroups = MutableStateFlow<List<PublicGroupSummary>>(emptyList())
    val publicGroups: StateFlow<List<PublicGroupSummary>> = _publicGroups.asStateFlow()

    private val _groupMetadataUpdates = MutableSharedFlow<SavedGroup>(extraBufferCapacity = 16)
    val groupMetadataUpdates: SharedFlow<SavedGroup> = _groupMetadataUpdates.asSharedFlow()

    private val _groupDissolvedEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val groupDissolvedEvents: SharedFlow<String> = _groupDissolvedEvents.asSharedFlow()

    private val _pttEvents = MutableSharedFlow<PttFloorEvent>(extraBufferCapacity = 32)
    val pttEvents: SharedFlow<PttFloorEvent> = _pttEvents.asSharedFlow()

    private val _incomingAudio = MutableSharedFlow<IncomingAudioChunk>(extraBufferCapacity = 128)
    val incomingAudio: SharedFlow<IncomingAudioChunk> = _incomingAudio.asSharedFlow()

    private var currentGroup: SavedGroup? = null
    private var currentRoomTopicPrefix: String? = null
    private var currentCallsign: String = "Radio"
    private var listenerJob: Job? = null
    private var heartbeatJob: Job? = null

    private val pendingLookups = ConcurrentHashMap<String, CompletableDeferred<SavedGroup?>>()
    private val publicGroupMap = ConcurrentHashMap<String, PublicGroupSummary>()

    fun start(scope: CoroutineScope) {
        mqtt.start(scope)
        observeMessages(scope)
        startPresenceRefresher(scope)
        scope.launch {
            mqtt.subscribe("$DIRECTORY_PREFIX/+")
        }
    }

    fun reconnect(scope: CoroutineScope) {
        scope.launch {
            mqtt.reconnectNow(scope)
        }
    }

    fun stop() {
        heartbeatJob?.cancel()
        listenerJob?.cancel()
        mqtt.stop()
    }

    suspend fun tuneGroup(
        scope: CoroutineScope,
        group: SavedGroup?,
        callsign: String
    ) {
        currentCallsign = callsign
        val prevPrefix = currentRoomTopicPrefix
        val prevGroup = currentGroup

        if (prevGroup != null && prevPrefix != null && prevGroup.channelCode != group?.channelCode) {
            publishPresence(
                channelCode = prevGroup.channelCode,
                prefix = prevPrefix,
                callsign = callsign,
                online = false,
                admin = prevGroup.creatorId == clientId
            )
            mqtt.unsubscribe("$prevPrefix/#")
        }

        _groupMembers.value = emptyList()
        currentGroup = group

        if (group == null) {
            currentRoomTopicPrefix = null
            mqtt.setLastWill(null, null, retain = false)
            heartbeatJob?.cancel()
            return
        }

        val code = group.channelCode
        val isAdmin = !group.builtInChannel && group.creatorId == clientId
        val roomId = ChannelCrypto.topicRoomId(code)
        val prefix = "walkienet/v1/r/$roomId"
        currentRoomTopicPrefix = prefix

        // Retained LWT so disconnects automatically mark this member offline in the group roster
        val lwtPayload = buildPresencePayload(clientId, callsign, online = false, admin = isAdmin)
        val encryptedLwt = ChannelCrypto.encrypt(code, lwtPayload)
        mqtt.setLastWill("$prefix/presence/$clientId", encryptedLwt, retain = true)

        mqtt.subscribe("$prefix/#")
        publishPresence(code, prefix, callsign, online = true, admin = isAdmin)

        // If we are the custom group creator, re-assert retained group info so late joiners always get it
        if (isAdmin) {
            publishGroupMetadata(group)
        }

        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(10_000L)
                val active = currentGroup
                val pfx = currentRoomTopicPrefix
                if (active != null && pfx != null) {
                    publishPresence(
                        channelCode = active.channelCode,
                        prefix = pfx,
                        callsign = currentCallsign,
                        online = true,
                        admin = !active.builtInChannel && active.creatorId == clientId
                    )
                }
            }
        }
    }

    suspend fun publishGroupMetadata(group: SavedGroup): Boolean {
        if (group.builtInChannel) return true
        val code = group.channelCode
        val roomId = ChannelCrypto.topicRoomId(code)
        val infoTopic = "walkienet/v1/r/$roomId/info"
        val json = JSONObject().apply {
            put("code", code)
            put("name", group.name)
            put("creatorId", group.creatorId)
            put("creatorCallsign", group.creatorCallsign)
            put("publicGroup", group.publicGroup)
            put("createdAtMs", group.createdAtMs)
            put("dissolved", false)
        }.toString().toByteArray(Charsets.UTF_8)

        val ok = mqtt.publish(infoTopic, ChannelCrypto.encrypt(code, json), retained = true)

        if (group.publicGroup) {
            val count = (_groupMembers.value.count { it.online }).coerceAtLeast(1)
            publishPublicDirectoryEntry(group, count)
        } else {
            removePublicDirectoryEntry(code)
        }
        return ok
    }

    suspend fun lookupGroupInfo(rawCode: String, timeoutMs: Long = 2200L): SavedGroup? {
        if (connectionState.value != BrokerConnectionState.CONNECTED) return null
        val code = rawCode.uppercase()
        val roomId = ChannelCrypto.topicRoomId(code)
        val infoTopic = "walkienet/v1/r/$roomId/info"
        val deferred = CompletableDeferred<SavedGroup?>()
        pendingLookups[code] = deferred

        val alreadyTuned = currentGroup?.channelCode == code
        if (!alreadyTuned) {
            mqtt.subscribe(infoTopic)
        }
        return try {
            withTimeoutOrNull(timeoutMs) {
                deferred.await()
            }
        } finally {
            pendingLookups.remove(code)
            if (!alreadyTuned) {
                mqtt.unsubscribe(infoTopic)
            }
        }
    }

    suspend fun leaveGroup(group: SavedGroup) {
        val roomId = ChannelCrypto.topicRoomId(group.channelCode)
        val presenceTopic = "walkienet/v1/r/$roomId/presence/$clientId"
        // Publish 0-byte retained payload to clear member from persistent group roster
        mqtt.publish(presenceTopic, ByteArray(0), retained = true)
    }

    suspend fun dissolveGroup(group: SavedGroup) {
        val code = group.channelCode
        val roomId = ChannelCrypto.topicRoomId(code)
        val infoTopic = "walkienet/v1/r/$roomId/info"
        val dissolvedJson = JSONObject().apply {
            put("code", code)
            put("name", group.name)
            put("creatorId", group.creatorId)
            put("dissolved", true)
        }.toString().toByteArray(Charsets.UTF_8)

        mqtt.publish(infoTopic, ChannelCrypto.encrypt(code, dissolvedJson), retained = true)
        removePublicDirectoryEntry(code)
        leaveGroup(group)
    }

    private suspend fun publishPublicDirectoryEntry(group: SavedGroup, memberCount: Int) {
        val roomId = ChannelCrypto.topicRoomId(group.channelCode)
        val json = JSONObject().apply {
            put("code", group.channelCode)
            put("name", group.name)
            put("creatorCallsign", group.creatorCallsign)
            put("memberCount", memberCount)
            put("updatedAtMs", System.currentTimeMillis())
        }.toString().toByteArray(Charsets.UTF_8)
        mqtt.publish("$DIRECTORY_PREFIX/$roomId", json, retained = true)
    }

    private suspend fun removePublicDirectoryEntry(channelCode: String) {
        val roomId = ChannelCrypto.topicRoomId(channelCode)
        mqtt.publish("$DIRECTORY_PREFIX/$roomId", ByteArray(0), retained = true)
    }

    suspend fun updateCallsign(callsign: String) {
        currentCallsign = callsign
        val active = currentGroup ?: return
        val prefix = currentRoomTopicPrefix ?: return
        publishPresence(
            channelCode = active.channelCode,
            prefix = prefix,
            callsign = callsign,
            online = true,
            admin = !active.builtInChannel && active.creatorId == clientId
        )
    }

    suspend fun sendPttSignal(
        channelCode: String,
        callsign: String,
        txId: String,
        acquired: Boolean
    ): Boolean {
        val prefix = currentRoomTopicPrefix ?: return false
        val json = JSONObject().apply {
            put("type", if (acquired) "ACQUIRE" else "RELEASE")
            put("senderId", clientId)
            put("callsign", callsign)
            put("txId", txId)
            put("ts", System.currentTimeMillis())
        }.toString().toByteArray(Charsets.UTF_8)

        val encrypted = ChannelCrypto.encrypt(channelCode, json)
        return mqtt.publish("$prefix/ptt", encrypted)
    }

    suspend fun sendAudioFrame(
        channelCode: String,
        callsign: String,
        txId: String,
        seq: Long,
        finalChunk: Boolean,
        adpcmBytes: ByteArray
    ): Boolean {
        val prefix = currentRoomTopicPrefix ?: return false
        val meta = JSONObject().apply {
            put("s", clientId)
            put("c", callsign)
            put("t", txId)
            put("q", seq)
            put("f", finalChunk)
        }.toString().toByteArray(Charsets.UTF_8)

        val frame = ByteArray(2 + meta.size + adpcmBytes.size).apply {
            this[0] = ((meta.size shr 8) and 0xFF).toByte()
            this[1] = (meta.size and 0xFF).toByte()
            System.arraycopy(meta, 0, this, 2, meta.size)
            if (adpcmBytes.isNotEmpty()) {
                System.arraycopy(adpcmBytes, 0, this, 2 + meta.size, adpcmBytes.size)
            }
        }
        val encrypted = ChannelCrypto.encrypt(channelCode, frame)
        return mqtt.publish("$prefix/audio", encrypted)
    }

    private suspend fun publishPresence(
        channelCode: String,
        prefix: String,
        callsign: String,
        online: Boolean,
        admin: Boolean
    ) {
        val payload = buildPresencePayload(clientId, callsign, online, admin)
        val encrypted = ChannelCrypto.encrypt(channelCode, payload)
        mqtt.publish("$prefix/presence/$clientId", encrypted, retained = true)
    }

    private fun buildPresencePayload(
        id: String,
        callsign: String,
        online: Boolean,
        admin: Boolean
    ): ByteArray {
        return JSONObject().apply {
            put("id", id)
            put("callsign", callsign)
            put("online", online)
            put("admin", admin)
            put("ts", System.currentTimeMillis())
        }.toString().toByteArray(Charsets.UTF_8)
    }

    private fun observeMessages(scope: CoroutineScope) {
        listenerJob?.cancel()
        listenerJob = scope.launch {
            mqtt.incomingMessages.collect { msg ->
                if (msg.topic.startsWith("$DIRECTORY_PREFIX/")) {
                    handleDirectoryMessage(msg.topic, msg.payload)
                    return@collect
                }

                // Check pending group lookups first
                if (msg.topic.endsWith("/info") && pendingLookups.isNotEmpty()) {
                    for ((lookupCode, deferred) in pendingLookups) {
                        val expectedTopic = "walkienet/v1/r/${ChannelCrypto.topicRoomId(lookupCode)}/info"
                        if (msg.topic == expectedTopic && msg.payload.isNotEmpty()) {
                            val decrypted = ChannelCrypto.decrypt(lookupCode, msg.payload)
                            val parsed = decrypted?.let { parseGroupInfo(it) }
                            deferred.complete(parsed)
                        }
                    }
                }

                val active = currentGroup ?: return@collect
                val prefix = currentRoomTopicPrefix ?: return@collect
                if (!msg.topic.startsWith("$prefix/")) return@collect

                val subtopic = msg.topic.removePrefix("$prefix/")

                // 0-byte retained presence means member left the group
                if (subtopic.startsWith("presence/") && msg.payload.isEmpty()) {
                    val leftId = subtopic.removePrefix("presence/")
                    val updated = _groupMembers.value.filterNot { it.clientId == leftId }
                    _groupMembers.value = updated
                    return@collect
                }

                if (msg.payload.isEmpty()) return@collect
                val decrypted = ChannelCrypto.decrypt(active.channelCode, msg.payload) ?: return@collect

                when {
                    subtopic == "audio" -> handleIncomingAudio(decrypted)
                    subtopic == "ptt" -> handleIncomingPtt(decrypted)
                    subtopic == "info" -> handleIncomingGroupInfo(active.channelCode, decrypted)
                    subtopic.startsWith("presence/") -> handleIncomingPresence(decrypted)
                }
            }
        }
    }

    private fun handleDirectoryMessage(topic: String, payload: ByteArray) {
        val roomId = topic.removePrefix("$DIRECTORY_PREFIX/")
        if (payload.isEmpty()) {
            publicGroupMap.remove(roomId)
        } else {
            try {
                val json = JSONObject(String(payload, Charsets.UTF_8))
                val code = json.optString("code")
                val name = json.optString("name")
                if (code.isNotBlank() && name.isNotBlank()) {
                    publicGroupMap[roomId] = PublicGroupSummary(
                        channelCode = code,
                        name = name,
                        creatorCallsign = json.optString("creatorCallsign", "Admin"),
                        memberCount = json.optInt("memberCount", 1),
                        updatedAtMs = json.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                }
            } catch (_: Exception) {
            }
        }
        _publicGroups.value = publicGroupMap.values
            .sortedByDescending { it.updatedAtMs }
            .take(30)
    }

    private fun parseGroupInfo(bytes: ByteArray): SavedGroup? {
        return try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            if (json.optBoolean("dissolved", false)) return null
            val code = json.optString("code")
            val name = json.optString("name")
            if (code.isBlank() || name.isBlank()) return null
            SavedGroup(
                channelCode = code,
                name = name,
                creatorId = json.optString("creatorId"),
                creatorCallsign = json.optString("creatorCallsign"),
                publicGroup = json.optBoolean("publicGroup", false),
                createdAtMs = json.optLong("createdAtMs", System.currentTimeMillis())
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun handleIncomingGroupInfo(channelCode: String, bytes: ByteArray) {
        try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            if (json.optBoolean("dissolved", false)) {
                _groupDissolvedEvents.tryEmit(channelCode)
                return
            }
            parseGroupInfo(bytes)?.let { _groupMetadataUpdates.tryEmit(it) }
        } catch (_: Exception) {
        }
    }

    private fun handleIncomingAudio(frame: ByteArray) {
        if (frame.size < 2) return
        val metaLen = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)
        if (metaLen <= 0 || 2 + metaLen > frame.size) return
        try {
            val metaStr = String(frame, 2, metaLen, Charsets.UTF_8)
            val json = JSONObject(metaStr)
            val senderId = json.optString("s")
            if (senderId.isBlank() || senderId == clientId) return
            val callsign = json.optString("c", "Operator")
            val txId = json.optString("t")
            val seq = json.optLong("q", 0L)
            val finalChunk = json.optBoolean("f", false)
            val audioBytes = frame.copyOfRange(2 + metaLen, frame.size)
            _incomingAudio.tryEmit(
                IncomingAudioChunk(
                    senderId = senderId,
                    senderCallsign = callsign,
                    txId = txId,
                    seq = seq,
                    finalChunk = finalChunk,
                    adpcmBytes = audioBytes
                )
            )
        } catch (_: Exception) {
        }
    }

    private fun handleIncomingPtt(bytes: ByteArray) {
        try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val senderId = json.optString("senderId")
            if (senderId.isBlank() || senderId == clientId) return
            val type = json.optString("type")
            val callsign = json.optString("callsign", "Operator")
            val txId = json.optString("txId")
            _pttEvents.tryEmit(
                PttFloorEvent(
                    senderId = senderId,
                    callsign = callsign,
                    txId = txId,
                    acquired = (type == "ACQUIRE")
                )
            )
        } catch (_: Exception) {
        }
    }

    private fun handleIncomingPresence(bytes: ByteArray) {
        try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val id = json.optString("id")
            if (id.isBlank()) return
            val callsign = json.optString("callsign", "Operator")
            val online = json.optBoolean("online", true)
            val admin = json.optBoolean("admin", false)
            val ts = json.optLong("ts", System.currentTimeMillis())

            val current = _groupMembers.value.toMutableList()
            current.removeAll { it.clientId == id }
            current.add(
                ChannelMember(
                    clientId = id,
                    callsign = callsign,
                    online = online,
                    admin = admin,
                    lastSeenMs = if (online) System.currentTimeMillis() else ts
                )
            )
            _groupMembers.value = current.sortedWith(
                compareByDescending<ChannelMember> { it.online }
                    .thenByDescending { it.admin }
                    .thenBy { it.callsign }
            )
        } catch (_: Exception) {
        }
    }

    private fun startPresenceRefresher(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                delay(10_000L)
                val cutoff = System.currentTimeMillis() - 28_000L
                val current = _groupMembers.value
                var changed = false
                val updated = current.map { member ->
                    if (member.online && member.clientId != clientId && member.lastSeenMs < cutoff) {
                        changed = true
                        member.copy(online = false)
                    } else {
                        member
                    }
                }
                if (changed) {
                    _groupMembers.value = updated
                }
            }
        }
    }
}
