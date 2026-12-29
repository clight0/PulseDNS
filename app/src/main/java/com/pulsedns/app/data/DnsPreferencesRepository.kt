package com.pulsedns.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pulsedns.app.model.DnsPresetServers
import com.pulsedns.app.model.DnsServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pulsedns_prefs")

data class DnsSettings(
    val selectedServerId: String = DnsPresetServers.defaultServer.id,
    val customServers: List<DnsServer> = emptyList(),
    val ipv6Enabled: Boolean = true
) {
    val allServers: List<DnsServer>
        get() = DnsPresetServers.presets + customServers

    val selectedServer: DnsServer
        get() = allServers.firstOrNull { it.id == selectedServerId } ?: DnsPresetServers.defaultServer
}

class DnsPreferencesRepository(private val context: Context) {

    val settingsFlow: Flow<DnsSettings> = context.dataStore.data.map { prefs ->
        val selectedId = prefs[KEY_SELECTED_SERVER_ID] ?: DnsPresetServers.defaultServer.id
        val customServersJson = prefs[KEY_CUSTOM_SERVERS_JSON] ?: "[]"
        val ipv6Enabled = prefs[KEY_IPV6_ENABLED] ?: true

        DnsSettings(
            selectedServerId = selectedId,
            customServers = decodeCustomServers(customServersJson),
            ipv6Enabled = ipv6Enabled
        )
    }

    suspend fun getCurrentSettings(): DnsSettings = settingsFlow.first()

    suspend fun selectServer(serverId: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SELECTED_SERVER_ID] = serverId
        }
    }

    suspend fun addCustomServer(
        name: String,
        dohUrl: String,
        bootstrapIps: List<String>
    ): DnsServer {
        val server = DnsServer(
            id = "custom_${UUID.randomUUID()}",
            name = name.trim(),
            dohUrl = dohUrl.trim(),
            description = "Özel DNS-over-HTTPS sunucusu",
            bootstrapIps = bootstrapIps,
            tags = listOf("Özel DoH"),
            isCustom = true
        )
        context.dataStore.edit { prefs ->
            val current = decodeCustomServers(prefs[KEY_CUSTOM_SERVERS_JSON] ?: "[]")
            val updated = current + server
            prefs[KEY_CUSTOM_SERVERS_JSON] = encodeCustomServers(updated)
            prefs[KEY_SELECTED_SERVER_ID] = server.id
        }
        return server
    }

    suspend fun deleteCustomServer(serverId: String) {
        context.dataStore.edit { prefs ->
            val current = decodeCustomServers(prefs[KEY_CUSTOM_SERVERS_JSON] ?: "[]")
            val updated = current.filterNot { it.id == serverId }
            prefs[KEY_CUSTOM_SERVERS_JSON] = encodeCustomServers(updated)
            if (prefs[KEY_SELECTED_SERVER_ID] == serverId) {
                prefs[KEY_SELECTED_SERVER_ID] = DnsPresetServers.defaultServer.id
            }
        }
    }

    suspend fun setIpv6Enabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_IPV6_ENABLED] = enabled
        }
    }

    companion object {
        private val KEY_SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        private val KEY_CUSTOM_SERVERS_JSON = stringPreferencesKey("custom_servers_json")
        private val KEY_IPV6_ENABLED = booleanPreferencesKey("ipv6_enabled")

        internal fun encodeCustomServers(servers: List<DnsServer>): String {
            val array = JSONArray()
            for (server in servers) {
                val obj = JSONObject()
                obj.put("id", server.id)
                obj.put("name", server.name)
                obj.put("dohUrl", server.dohUrl)
                val ips = JSONArray()
                server.bootstrapIps.forEach { ips.put(it) }
                obj.put("bootstrapIps", ips)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun decodeCustomServers(json: String): List<DnsServer> {
            return try {
                val array = JSONArray(json)
                val result = mutableListOf<DnsServer>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val ipsArray = obj.optJSONArray("bootstrapIps")
                    val ips = mutableListOf<String>()
                    if (ipsArray != null) {
                        for (j in 0 until ipsArray.length()) {
                            val ip = ipsArray.optString(j)
                            if (ip.isNotBlank()) ips.add(ip)
                        }
                    }
                    result.add(
                        DnsServer(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            dohUrl = obj.getString("dohUrl"),
                            description = "Özel DNS-over-HTTPS sunucusu",
                            bootstrapIps = ips,
                            tags = listOf("Özel DoH"),
                            isCustom = true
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
