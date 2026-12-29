package com.pulsedns.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pulsedns.app.model.OpenVpnServer
import com.pulsedns.app.model.VpnEngineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.openVpnDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pulsedns_openvpn_settings"
)

data class OpenVpnSettings(
    val engineMode: VpnEngineMode = VpnEngineMode.TCP_443_OPENVPN,
    val liveServers: List<OpenVpnServer> = emptyList(),
    val customProfiles: List<OpenVpnServer> = emptyList(),
    val selectedServerId: String? = null,
    val lastSyncedAtMs: Long = 0L
) {
    val allServers: List<OpenVpnServer>
        get() = customProfiles + liveServers

    val selectedServer: OpenVpnServer?
        get() = allServers.firstOrNull { it.id == selectedServerId } ?: allServers.firstOrNull()
}

class OpenVpnRepository(private val context: Context) {

    private object Keys {
        val ENGINE_MODE = stringPreferencesKey("vpn_engine_mode")
        val LIVE_SERVERS_JSON = stringPreferencesKey("live_tcp443_servers_json")
        val CUSTOM_PROFILES_JSON = stringPreferencesKey("custom_ovpn_profiles_json")
        val SELECTED_SERVER_ID = stringPreferencesKey("selected_ovpn_server_id")
        val LAST_SYNCED_AT_MS = longPreferencesKey("live_tcp443_last_synced_ms")
    }

    val settingsFlow: Flow<OpenVpnSettings> = context.openVpnDataStore.data.map { prefs ->
        val mode = prefs[Keys.ENGINE_MODE]?.let { raw ->
            runCatching { VpnEngineMode.valueOf(raw) }.getOrNull()
        } ?: VpnEngineMode.TCP_443_OPENVPN
        val live = decodeServers(prefs[Keys.LIVE_SERVERS_JSON], isCustom = false)
        val custom = decodeServers(prefs[Keys.CUSTOM_PROFILES_JSON], isCustom = true)
        val selectedId = prefs[Keys.SELECTED_SERVER_ID]
        val syncedAt = prefs[Keys.LAST_SYNCED_AT_MS] ?: 0L

        OpenVpnSettings(
            engineMode = mode,
            liveServers = live,
            customProfiles = custom,
            selectedServerId = selectedId,
            lastSyncedAtMs = syncedAt
        )
    }

    suspend fun getCurrentSettings(): OpenVpnSettings = settingsFlow.first()

    suspend fun setEngineMode(mode: VpnEngineMode) {
        context.openVpnDataStore.edit { prefs ->
            prefs[Keys.ENGINE_MODE] = mode.name
        }
    }

    suspend fun replaceLiveServers(servers: List<OpenVpnServer>) {
        context.openVpnDataStore.edit { prefs ->
            prefs[Keys.LIVE_SERVERS_JSON] = encodeServers(servers)
            prefs[Keys.LAST_SYNCED_AT_MS] = System.currentTimeMillis()
            val currentSelected = prefs[Keys.SELECTED_SERVER_ID]
            val customIds = decodeServers(prefs[Keys.CUSTOM_PROFILES_JSON], true).map { it.id }.toSet()
            val stillValid = currentSelected != null &&
                (currentSelected in customIds || servers.any { it.id == currentSelected })
            if (!stillValid) {
                prefs[Keys.SELECTED_SERVER_ID] = servers.firstOrNull()?.id ?: ""
            }
        }
    }

    suspend fun selectServer(serverId: String) {
        context.openVpnDataStore.edit { prefs ->
            prefs[Keys.SELECTED_SERVER_ID] = serverId
        }
    }

    suspend fun addCustomProfile(
        name: String,
        host: String,
        port: Int,
        protocol: String,
        ovpnConfig: String
    ): OpenVpnServer {
        val profile = OpenVpnServer(
            id = "custom_ovpn_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            hostName = host,
            ip = host,
            port = port,
            protocol = protocol,
            countryLong = "Özel .ovpn",
            countryShort = "XX",
            pingMs = 0,
            speedBps = 0L,
            ovpnConfig = ovpnConfig,
            isCustom = true
        )
        context.openVpnDataStore.edit { prefs ->
            val current = decodeServers(prefs[Keys.CUSTOM_PROFILES_JSON], isCustom = true).toMutableList()
            current.add(0, profile)
            prefs[Keys.CUSTOM_PROFILES_JSON] = encodeServers(current)
            prefs[Keys.SELECTED_SERVER_ID] = profile.id
            prefs[Keys.ENGINE_MODE] = VpnEngineMode.TCP_443_OPENVPN.name
        }
        return profile
    }

    suspend fun deleteCustomProfile(profileId: String) {
        context.openVpnDataStore.edit { prefs ->
            val updated = decodeServers(prefs[Keys.CUSTOM_PROFILES_JSON], isCustom = true)
                .filterNot { it.id == profileId }
            prefs[Keys.CUSTOM_PROFILES_JSON] = encodeServers(updated)
            if (prefs[Keys.SELECTED_SERVER_ID] == profileId) {
                val fallback = updated.firstOrNull()?.id
                    ?: decodeServers(prefs[Keys.LIVE_SERVERS_JSON], isCustom = false).firstOrNull()?.id
                    ?: ""
                prefs[Keys.SELECTED_SERVER_ID] = fallback
            }
        }
    }

    private fun encodeServers(servers: List<OpenVpnServer>): String {
        val array = JSONArray()
        for (s in servers) {
            val obj = JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("hostName", s.hostName)
                .put("ip", s.ip)
                .put("port", s.port)
                .put("protocol", s.protocol)
                .put("countryLong", s.countryLong)
                .put("countryShort", s.countryShort)
                .put("pingMs", s.pingMs)
                .put("speedBps", s.speedBps)
                .put("ovpnConfig", s.ovpnConfig)
            array.put(obj)
        }
        return array.toString()
    }

    private fun decodeServers(rawJson: String?, isCustom: Boolean): List<OpenVpnServer> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val ovpnConfig = obj.optString("ovpnConfig").takeIf { it.isNotBlank() } ?: continue
                    add(
                        OpenVpnServer(
                            id = id,
                            name = obj.optString("name", "OpenVPN TCP 443"),
                            hostName = obj.optString("hostName", ""),
                            ip = obj.optString("ip", ""),
                            port = obj.optInt("port", 443),
                            protocol = obj.optString("protocol", "tcp"),
                            countryLong = obj.optString("countryLong", "Unknown"),
                            countryShort = obj.optString("countryShort", "XX"),
                            pingMs = obj.optInt("pingMs", 0),
                            speedBps = obj.optLong("speedBps", 0L),
                            ovpnConfig = ovpnConfig,
                            isCustom = isCustom
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
