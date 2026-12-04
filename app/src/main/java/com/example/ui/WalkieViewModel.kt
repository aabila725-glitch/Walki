package com.example.ui

import androidx.lifecycle.ViewModel
import com.example.data.ChannelMember
import com.example.data.PublicGroupSummary
import com.example.data.SavedGroup
import com.example.data.TransmissionLogItem
import com.example.network.BrokerConnectionState
import com.example.service.WalkieRadioRuntime
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

enum class RadioStatus {
    NO_CHANNEL,
    OFFLINE,
    STANDBY,
    TRANSMITTING,
    RECEIVING,
    BUSY
}

data class WalkieConsoleUiState(
    val isReady: Boolean = false,
    val isRegistered: Boolean = false,
    val clientId: String = "",
    val fullName: String = "",
    val callsign: String = "Radio",
    val phoneNumber: String = "",
    val unitOrCity: String = "",
    val connectionState: BrokerConnectionState = BrokerConnectionState.CONNECTING,
    val brokerLabel: String = "",
    val savedGroups: List<SavedGroup> = emptyList(),
    val publicGroups: List<PublicGroupSummary> = emptyList(),
    val activeGroup: SavedGroup? = null,
    val groupMembers: List<ChannelMember> = emptyList(),
    val radioStatus: RadioStatus = RadioStatus.NO_CHANNEL,
    val activeSpeakerCallsign: String = "",
    val micLevel: Float = 0f,
    val speakerLevel: Float = 0f,
    val txElapsedMillis: Long = 0L,
    val rogerBeepEnabled: Boolean = true,
    val speakerphoneEnabled: Boolean = true,
    val backgroundStandbyEnabled: Boolean = true,
    val isJoiningGroup: Boolean = false,
    val joinLookupFailedCode: String? = null,
    val newlyCreatedGroup: SavedGroup? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val transmissionLogs: List<TransmissionLogItem> = emptyList()
)

class WalkieViewModel(
    private val runtime: WalkieRadioRuntime
) : ViewModel() {

    val uiState: StateFlow<WalkieConsoleUiState> = runtime.uiState

    init {
        runtime.onUiAttached()
    }

    fun completeRegistration(
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) = runtime.completeRegistration(fullName, callsign, phoneNumber, unitOrCity)

    fun resetRegistration() = runtime.resetRegistration()

    fun reconnectInternet() = runtime.reconnectInternet()

    fun selectGroup(channelCode: String) = runtime.selectGroup(channelCode)

    fun createGroup(name: String, customCode: String, isPublic: Boolean) =
        runtime.createGroup(name, customCode, isPublic)

    fun dismissCreatedGroupDialog() = runtime.dismissCreatedGroupDialog()

    fun joinGroupByCode(
        rawCode: String,
        forceIfMissing: Boolean = false,
        onJoined: () -> Unit = {}
    ) = runtime.joinGroupByCode(rawCode, forceIfMissing, onJoined)

    fun clearJoinLookupError() = runtime.clearJoinLookupError()

    fun joinPublicGroup(summary: PublicGroupSummary) = runtime.joinPublicGroup(summary)

    fun renameActiveGroup(newName: String) = runtime.renameActiveGroup(newName)

    fun leaveActiveGroup() = runtime.leaveActiveGroup()

    fun dissolveActiveGroup() = runtime.dissolveActiveGroup()

    fun updateCallsign(newCallsign: String) = runtime.updateCallsign(newCallsign)

    fun toggleRogerBeep() = runtime.toggleRogerBeep()

    fun toggleSpeakerphone() = runtime.toggleSpeakerphone()

    fun toggleBackgroundStandby() = runtime.toggleBackgroundStandby()

    fun startTalking() = runtime.startTalking()

    fun stopTalking() = runtime.stopTalking()

    fun clearBannerMessages() = runtime.clearBannerMessages()

    override fun onCleared() {
        super.onCleared()
        runtime.onUiDetached()
    }

    companion object {
        fun normalizeChannelCode(raw: String): String {
            return raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)
        }

        fun isValidChannelCode(code: String): Boolean {
            return code.length in 4..12 && code.all { it in 'A'..'Z' || it in '0'..'9' }
        }

        fun generateChannelCode(): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            return buildString(6) {
                repeat(6) {
                    append(chars[Random.nextInt(chars.length)])
                }
            }
        }
    }
}
