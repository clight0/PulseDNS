package com.pulsedns.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.WireGuardDnsPreset
import com.pulsedns.app.model.WireGuardDpiMode
import com.pulsedns.app.model.WireGuardProfile
import com.pulsedns.app.model.WireGuardTuningOptions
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
    val profiles: List<WireGuardProfile> = emptyList(),
    val tuning: WireGuardTuningOptions = WireGuardTuningOptions()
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

        val tuning = WireGuardTuningOptions(
            ipv4Only = prefs[KEY_WG_IPV4_ONLY] ?: true,
            mtu = (prefs[KEY_WG_MTU] ?: WireGuardTuningOptions.DEFAULT_LOW_SPEED_MTU).coerceIn(1140, 1420),
            preferredWarpPort = prefs[KEY_WG_PREFERRED_PORT] ?: WireGuardTuningOptions.DEFAULT_PREFERRED_PORT,
            dnsPreset = WireGuardDnsPreset.fromId(prefs[KEY_WG_DNS_PRESET]),
            dpiMode = WireGuardDpiMode.fromId(prefs[KEY_WG_DPI_MODE]),
            keepaliveSeconds = WireGuardTuningOptions.DEFAULT_LOW_SPEED_KEEPALIVE,
            autoOptimizeOnStall = prefs[KEY_WG_AUTO_OPTIMIZE] ?: true
        )

        WireGuardSettings(
            activeMode = mode,
            selectedProfileId = selectedId,
            profiles = decodeProfiles(profilesJson),
            tuning = tuning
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

    suspend fun setIpv4Only(ipv4Only: Boolean) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_WG_IPV4_ONLY] = ipv4Only
        }
    }

    suspend fun setMtu(mtu: Int) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_WG_MTU] = mtu.coerceIn(1140, 1420)
        }
    }

    suspend fun setPreferredWarpPort(port: Int) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_WG_PREFERRED_PORT] = port
        }
    }

    suspend fun setDnsPreset(preset: WireGuardDnsPreset) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_WG_DNS_PRESET] = preset.id
        }
    }

    suspend fun setDpiMode(mode: WireGuardDpiMode) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_WG_DPI_MODE] = mode.id
        }
    }

    suspend fun setAutoOptimizeOnStall(enabled: Boolean) {
        context.wgDataStore.edit { prefs ->
            prefs[KEY_WG_AUTO_OPTIMIZE] = enabled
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

    suspend fun updateProfileConfig(
        profileId: String,
        newConfigText: String,
        newEndpointPreview: String,
        newAddressPreview: String,
        newDnsPreview: String
    ) {
        context.wgDataStore.edit { prefs ->
            val current = decodeProfiles(prefs[KEY_PROFILES_JSON] ?: "[]")
            val updated = current.map { profile ->
                if (profile.id == profileId) {
                    profile.copy(
                        configText = newConfigText,
                        endpointPreview = newEndpointPreview,
                        addressPreview = newAddressPreview,
                        dnsPreview = newDnsPreview
                    )
                } else {
                    profile
                }
            }
            prefs[KEY_PROFILES_JSON] = encodeProfiles(updated)
        }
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
        private val KEY_WG_IPV4_ONLY = booleanPreferencesKey("wg_ipv4_only")
        private val KEY_WG_MTU = intPreferencesKey("wg_mtu")
        private val KEY_WG_PREFERRED_PORT = intPreferencesKey("wg_preferred_port")
        private val KEY_WG_DNS_PRESET = stringPreferencesKey("wg_dns_preset")
        private val KEY_WG_DPI_MODE = stringPreferencesKey("wg_dpi_mode")
        private val KEY_WG_AUTO_OPTIMIZE = booleanPreferencesKey("wg_auto_optimize")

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
