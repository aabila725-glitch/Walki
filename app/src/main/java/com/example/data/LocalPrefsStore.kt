package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.walkieDataStore by preferencesDataStore(name = "walkienet_prefs")

data class LocalWalkiePrefs(
    val isRegistered: Boolean = false,
    val clientId: String = "",
    val operatorId: String = "",
    val fullName: String = "",
    val callsign: String = "",
    val phoneNumber: String = "",
    val unitOrCity: String = "",
    val registeredAtMs: Long = 0L,
    val savedGroups: List<SavedGroup> = emptyList(),
    val activeChannelCode: String? = null,
    val rogerBeepEnabled: Boolean = true,
    val speakerphoneEnabled: Boolean = true,
    val backgroundStandbyEnabled: Boolean = true
)

class LocalPrefsStore(private val context: Context) {

    companion object {
        private val KEY_IS_REGISTERED = booleanPreferencesKey("is_registered")
        private val KEY_CLIENT_ID = stringPreferencesKey("client_id")
        private val KEY_OPERATOR_ID = stringPreferencesKey("operator_id")
        private val KEY_FULL_NAME = stringPreferencesKey("full_name")
        private val KEY_CALLSIGN = stringPreferencesKey("callsign")
        private val KEY_PHONE_NUMBER = stringPreferencesKey("phone_number")
        private val KEY_UNIT_CITY = stringPreferencesKey("unit_or_city")
        private val KEY_REGISTERED_AT_MS = stringPreferencesKey("registered_at_ms")
        private val KEY_SAVED_GROUPS = stringPreferencesKey("saved_channels_json")
        private val KEY_ACTIVE_CHANNEL = stringPreferencesKey("active_channel_code")
        private val KEY_ROGER_BEEP = booleanPreferencesKey("roger_beep_enabled")
        private val KEY_SPEAKERPHONE = booleanPreferencesKey("speakerphone_enabled")
        private val KEY_BACKGROUND_STANDBY = booleanPreferencesKey("background_standby_enabled")

        fun isValidFullName(raw: String): Boolean = raw.trim().length in 2..40

        fun isValidCallsign(raw: String): Boolean = raw.trim().length in 2..24

        fun normalizePhoneNumber(raw: String): String {
            val trimmed = raw.trim()
            val hasLeadingPlus = trimmed.startsWith("+")
            val digits = trimmed.filter { it.isDigit() }
            return if (hasLeadingPlus && digits.isNotEmpty()) "+$digits" else digits
        }

        fun isValidPhoneNumber(raw: String): Boolean {
            val digitsCount = raw.count { it.isDigit() }
            return digitsCount in 9..15
        }
    }

    val prefsFlow: Flow<LocalWalkiePrefs> = context.walkieDataStore.data.map { prefs ->
        val customGroups = decodeGroups(prefs[KEY_SAVED_GROUPS].orEmpty())
            .filterNot { BuiltInChannels.isBuiltIn(it.channelCode) }
        val mergedGroups = customGroups + BuiltInChannels.ALL
        val activeCode = prefs[KEY_ACTIVE_CHANNEL]?.takeIf { code ->
            code.isNotBlank() && mergedGroups.any { it.channelCode == code }
        } ?: BuiltInChannels.DEFAULT_CODE

        LocalWalkiePrefs(
            isRegistered = prefs[KEY_IS_REGISTERED] ?: false,
            clientId = prefs[KEY_CLIENT_ID].orEmpty(),
            operatorId = prefs[KEY_OPERATOR_ID].orEmpty(),
            fullName = prefs[KEY_FULL_NAME].orEmpty(),
            callsign = prefs[KEY_CALLSIGN].orEmpty(),
            phoneNumber = prefs[KEY_PHONE_NUMBER].orEmpty(),
            unitOrCity = prefs[KEY_UNIT_CITY].orEmpty(),
            registeredAtMs = prefs[KEY_REGISTERED_AT_MS]?.toLongOrNull() ?: 0L,
            savedGroups = mergedGroups,
            activeChannelCode = activeCode,
            rogerBeepEnabled = prefs[KEY_ROGER_BEEP] ?: true,
            speakerphoneEnabled = prefs[KEY_SPEAKERPHONE] ?: true,
            backgroundStandbyEnabled = prefs[KEY_BACKGROUND_STANDBY] ?: true
        )
    }

    suspend fun ensureInitialized(): LocalWalkiePrefs {
        val current = prefsFlow.first()
        val needsId = current.clientId.isBlank()
        val rawPrefs = context.walkieDataStore.data.first()
        val needsDefaultActive = rawPrefs[KEY_ACTIVE_CHANNEL].isNullOrBlank()

        if (!needsId && !needsDefaultActive) {
            return current
        }

        val newId = current.clientId.ifBlank { "wn_${UUID.randomUUID().toString().take(10)}" }
        val active = current.activeChannelCode ?: BuiltInChannels.DEFAULT_CODE

        context.walkieDataStore.edit { prefs ->
            prefs[KEY_CLIENT_ID] = newId
            if (prefs[KEY_ACTIVE_CHANNEL].isNullOrBlank()) {
                prefs[KEY_ACTIVE_CHANNEL] = active
            }
        }
        return current.copy(
            clientId = newId,
            activeChannelCode = active
        )
    }

    suspend fun completeRegistration(
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) {
        val cleanName = fullName.trim().take(40)
        val cleanCallsign = callsign.trim().take(24)
        val cleanPhone = normalizePhoneNumber(phoneNumber).take(16)
        val cleanUnit = unitOrCity.trim().take(32)
        if (!isValidFullName(cleanName) || !isValidCallsign(cleanCallsign) || !isValidPhoneNumber(cleanPhone)) {
            return
        }
        val nowMs = System.currentTimeMillis()
        context.walkieDataStore.edit { prefs ->
            if (prefs[KEY_CLIENT_ID].isNullOrBlank()) {
                prefs[KEY_CLIENT_ID] = "wn_${UUID.randomUUID().toString().take(10)}"
            }
            prefs[KEY_IS_REGISTERED] = true
            prefs[KEY_FULL_NAME] = cleanName
            prefs[KEY_CALLSIGN] = cleanCallsign
            prefs[KEY_PHONE_NUMBER] = cleanPhone
            prefs[KEY_UNIT_CITY] = cleanUnit
            if (prefs[KEY_REGISTERED_AT_MS].isNullOrBlank()) {
                prefs[KEY_REGISTERED_AT_MS] = nowMs.toString()
            }
            if (prefs[KEY_ACTIVE_CHANNEL].isNullOrBlank()) {
                prefs[KEY_ACTIVE_CHANNEL] = BuiltInChannels.DEFAULT_CODE
            }
        }
    }

    suspend fun setOperatorId(operatorId: String, fullName: String? = null) {
        val cleanId = operatorId.trim().take(40)
        if (cleanId.isBlank()) return
        context.walkieDataStore.edit { prefs ->
            prefs[KEY_OPERATOR_ID] = cleanId
            if (fullName != null && fullName.isNotBlank()) {
                prefs[KEY_FULL_NAME] = fullName.trim().take(40)
            }
            if (prefs[KEY_CLIENT_ID].isNullOrBlank()) {
                prefs[KEY_CLIENT_ID] = "op_$cleanId"
            }
            prefs[KEY_IS_REGISTERED] = true
        }
    }

    suspend fun clearOperatorId() {
        context.walkieDataStore.edit { prefs ->
            prefs.remove(KEY_OPERATOR_ID)
        }
    }

    suspend fun resetRegistration() {
        context.walkieDataStore.edit { prefs ->
            prefs[KEY_IS_REGISTERED] = false
        }
    }

    suspend fun setCallsign(callsign: String) {
        val clean = callsign.trim().take(24)
        if (clean.length < 2) return
        context.walkieDataStore.edit { it[KEY_CALLSIGN] = clean }
    }

    suspend fun upsertAndSelectGroup(group: SavedGroup) {
        context.walkieDataStore.edit { prefs ->
            if (!BuiltInChannels.isBuiltIn(group.channelCode)) {
                val customList = decodeGroups(prefs[KEY_SAVED_GROUPS].orEmpty())
                    .filterNot { it.channelCode == group.channelCode || BuiltInChannels.isBuiltIn(it.channelCode) }
                val updated = listOf(group.copy(builtInChannel = false)) + customList
                prefs[KEY_SAVED_GROUPS] = encodeGroups(updated.take(30))
            }
            prefs[KEY_ACTIVE_CHANNEL] = group.channelCode
        }
    }

    suspend fun updateGroupMetadata(group: SavedGroup) {
        if (BuiltInChannels.isBuiltIn(group.channelCode)) return
        context.walkieDataStore.edit { prefs ->
            val currentList = decodeGroups(prefs[KEY_SAVED_GROUPS].orEmpty())
            val exists = currentList.any { it.channelCode == group.channelCode }
            if (exists) {
                val updated = currentList.map { existing ->
                    if (existing.channelCode == group.channelCode) {
                        existing.copy(
                            name = group.name,
                            creatorId = group.creatorId.ifBlank { existing.creatorId },
                            creatorCallsign = group.creatorCallsign.ifBlank { existing.creatorCallsign },
                            publicGroup = group.publicGroup
                        )
                    } else {
                        existing
                    }
                }
                prefs[KEY_SAVED_GROUPS] = encodeGroups(updated)
            }
        }
    }

    suspend fun selectActiveGroup(channelCode: String?) {
        context.walkieDataStore.edit { prefs ->
            if (channelCode.isNullOrBlank()) {
                prefs[KEY_ACTIVE_CHANNEL] = BuiltInChannels.DEFAULT_CODE
            } else {
                prefs[KEY_ACTIVE_CHANNEL] = channelCode
            }
        }
    }

    suspend fun removeGroup(channelCode: String) {
        if (BuiltInChannels.isBuiltIn(channelCode)) return
        context.walkieDataStore.edit { prefs ->
            val updated = decodeGroups(prefs[KEY_SAVED_GROUPS].orEmpty())
                .filterNot { it.channelCode == channelCode || BuiltInChannels.isBuiltIn(it.channelCode) }
            prefs[KEY_SAVED_GROUPS] = encodeGroups(updated)
            if (prefs[KEY_ACTIVE_CHANNEL] == channelCode) {
                prefs[KEY_ACTIVE_CHANNEL] = updated.firstOrNull()?.channelCode ?: BuiltInChannels.DEFAULT_CODE
            }
        }
    }

    suspend fun setRogerBeep(enabled: Boolean) {
        context.walkieDataStore.edit { it[KEY_ROGER_BEEP] = enabled }
    }

    suspend fun setSpeakerphone(enabled: Boolean) {
        context.walkieDataStore.edit { it[KEY_SPEAKERPHONE] = enabled }
    }

    suspend fun setBackgroundStandby(enabled: Boolean) {
        context.walkieDataStore.edit { it[KEY_BACKGROUND_STANDBY] = enabled }
    }

    private fun encodeGroups(groups: List<SavedGroup>): String {
        val arr = JSONArray()
        for (g in groups) {
            arr.put(JSONObject().apply {
                put("code", g.channelCode)
                put("name", g.name)
                put("creatorId", g.creatorId)
                put("creatorCallsign", g.creatorCallsign)
                put("publicGroup", g.publicGroup)
                put("createdAtMs", g.createdAtMs)
            })
        }
        return arr.toString()
    }

    private fun decodeGroups(json: String): List<SavedGroup> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val code = obj.optString("code")
                    val name = obj.optString("name")
                    if (code.isNotBlank()) {
                        add(
                            SavedGroup(
                                channelCode = code,
                                name = name.ifBlank { "Grup $code" },
                                creatorId = obj.optString("creatorId"),
                                creatorCallsign = obj.optString("creatorCallsign"),
                                publicGroup = obj.optBoolean("publicGroup", false),
                                builtInChannel = BuiltInChannels.isBuiltIn(code),
                                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
