package com.example.data

data class SavedGroup(
    val channelCode: String,
    val name: String,
    val creatorId: String = "",
    val creatorCallsign: String = "",
    val publicGroup: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PublicGroupSummary(
    val channelCode: String,
    val name: String,
    val creatorCallsign: String,
    val memberCount: Int,
    val updatedAtMs: Long
)

data class ChannelMember(
    val clientId: String,
    val callsign: String,
    val online: Boolean,
    val admin: Boolean,
    val lastSeenMs: Long
)

data class IncomingAudioChunk(
    val senderId: String,
    val senderCallsign: String,
    val txId: String,
    val seq: Long,
    val finalChunk: Boolean,
    val adpcmBytes: ByteArray
)

data class TransmissionLogItem(
    val txId: String,
    val senderCallsign: String,
    val selfTransmission: Boolean,
    val durationMillis: Long,
    val timestampMillis: Long
)
