package com.example.data

data class SavedGroup(
    val channelCode: String,
    val name: String,
    val creatorId: String = "",
    val creatorCallsign: String = "",
    val publicGroup: Boolean = false,
    val builtInChannel: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

object BuiltInChannels {
    const val DEFAULT_CODE = "CH01"

    val ALL: List<SavedGroup> = listOf(
        SavedGroup("CH01", "Channel 1 • Umum", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH02", "Channel 2 • Tim A", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH03", "Channel 3 • Tim B", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH04", "Channel 4 • Touring", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH05", "Channel 5 • Konvoi", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH06", "Channel 6 • Lapangan", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH07", "Channel 7 • Keluarga", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH08", "Channel 8 • Komunitas", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH09", "Channel 9 • Siaga", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L),
        SavedGroup("CH10", "Channel 10 • Darurat", creatorId = "system", creatorCallsign = "Publik", publicGroup = true, builtInChannel = true, createdAtMs = 0L)
    )

    private val codeSet = ALL.map { it.channelCode }.toSet()

    fun isBuiltIn(channelCode: String): Boolean = channelCode.uppercase() in codeSet
}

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
