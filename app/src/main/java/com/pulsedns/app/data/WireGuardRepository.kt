package com.pulsedns.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.WireGuardProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.wgDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulsedns_wg_prefs")

data class WireGuardSettings(
    val activeMode: AppProtectionMode = AppProtectionMode.DNS_ONLY,
    val selectedProfileId: String? = null,
    val profiles: List<WireGuardProfile> = emptyList()
) {
    val selectedProfile: WireGuardProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()
}

class WireGuardRepository(private val context: Context) {

    val settingsFlow: Flow<WireGuardSettings> = context.wgDataStore.data.map { prefs ->
        val modeName = prefs[KEY_ACTIVE_MODE] ?: AppProtectionMode.DNS_ONLY.name
        val mode = try {
            AppProtectionMode.valueOf(modeName)
        } catch (_: Exception) {
            AppProtectionMode.DNS_ONLY
        }
        val selectedId = prefs[KEY_SELECTED_PROFILE_ID]
        val profilesJson = prefs[KEY_PROFILES_JSON] ?: "[]"

        WireGuardSettings(
            activeMode = mode,
            selectedProfileId = selectedId,
            profiles = decodeProfiles(profilesJson)
        )
    }

    suspend fun getCurrentSettings(): WireGuardSettings = settingsFlow.first()

    suspend fun setActiveMode(mode: AppProtectionMode) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_ACTIVE_MODE] = mode.name
        }
    }

    suspend fun selectProfile(profileId: String) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_SELECTED_PROFILE_ID] = profileId
        }
    }

    suspend fun addProfile(
        name: String,
        normalizedConfig: String,
        endpointPreview: String,
        addressPreview: String,
        dnsPreview: String
    ): WireGuardProfile {
        val profile = WireGuardProfile(
            id = "wg_${UUID.randomUUID()}",
            name = name.trim(),
            configText = normalizedConfig,
            endpointPreview = endpointPreview,
            addressPreview = addressPreview,
            dnsPreview = dnsPreview,
            createdAtMs = System.currentTimeMillis()
        )
        context.wgDataStore.edit { prefs ->
            val current = decodeProfiles(prefs[KEY_PROFILES_JSON] ?: "[]")
            val updated = listOf(profile) + current
            prefs[KEY_PROFILES_JSON] = encodeProfiles(updated)
            prefs[KEY_SELECTED_PROFILE_ID] = profile.id
        }
        return profile
    }

    suspend fun deleteProfile(profileId: String) {
        context.wgDataStore.edit { prefs ->
            val current = decodeProfiles(prefs[KEY_PROFILES_JSON] ?: "[]")
            val updated = current.filterNot { it.id == profileId }
            prefs[KEY_PROFILES_JSON] = encodeProfiles(updated)
            if (prefs[KEY_SELECTED_PROFILE_ID] == profileId) {
                val nextId = updated.firstOrNull()?.id
                if (nextId != null) {
                    prefs[KEY_SELECTED_PROFILE_ID] = nextId
                } else {
                    prefs.remove(KEY_SELECTED_PROFILE_ID)
                }
            }
        }
    }

    companion object {
        private val KEY_ACTIVE_MODE = stringPreferencesKey("active_mode")
        private val KEY_SELECTED_PROFILE_ID = stringPreferencesKey("selected_wg_profile_id")
        private val KEY_PROFILES_JSON = stringPreferencesKey("wg_profiles_json")

        internal fun encodeProfiles(profiles: List<WireGuardProfile>): String {
            val array = JSONArray()
            for (profile in profiles) {
                val obj = JSONObject()
                obj.put("id", profile.id)
                obj.put("name", profile.name)
                obj.put("configText", profile.configText)
                obj.put("endpointPreview", profile.endpointPreview)
                obj.put("addressPreview", profile.addressPreview)
                obj.put("dnsPreview", profile.dnsPreview)
                obj.put("createdAtMs", profile.createdAtMs)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun decodeProfiles(json: String): List<WireGuardProfile> {
            return try {
                val array = JSONArray(json)
                val result = mutableListOf<WireGuardProfile>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    result.add(
                        WireGuardProfile(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            configText = obj.getString("configText"),
                            endpointPreview = obj.optString("endpointPreview", ""),
                            addressPreview = obj.optString("addressPreview", ""),
                            dnsPreview = obj.optString("dnsPreview", ""),
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
                result
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
