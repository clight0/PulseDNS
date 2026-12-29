package com.pulsedns.app.net

import com.pulsedns.app.model.ParsedWireGuardMetadata
import com.pulsedns.app.model.WireGuardConfigHelper
import org.amnezia.awg.crypto.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Generates a unique, device-local WireGuard keypair and registers it directly with
 * Cloudflare WARP (free, no account/login required). Every user gets their own private key.
 */
object CloudflareWarpProvisioner {

    private const val REG_ENDPOINT = "https://api.cloudflareclient.com/v0a2158/reg"
    private const val DEFAULT_WARP_PORT = 4500
    private const val DEFAULT_MTU = 1220
    private const val DEFAULT_KEEPALIVE = 15
    private const val DEFAULT_DNS = "1.1.1.1, 8.8.8.8"
    private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    private val ISO_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.000'Z'")
        .withZone(ZoneOffset.UTC)

    private val client: OkHttpClient by lazy {
        val fallbackIps = listOf("162.159.137.105", "162.159.138.105").mapNotNull {
            try {
                InetAddress.getByName(it)
            } catch (_: Exception) {
                null
            }
        }
        val safeDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                return try {
                    Dns.SYSTEM.lookup(hostname)
                } catch (e: Exception) {
                    if (hostname.equals("api.cloudflareclient.com", ignoreCase = true) && fallbackIps.isNotEmpty()) {
                        fallbackIps
                    } else {
                        throw e
                    }
                }
            }
        }
        OkHttpClient.Builder()
            .dns(safeDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(22, TimeUnit.SECONDS)
            .build()
    }

    suspend fun provisionFreeWarpProfile(
        customPort: Int = DEFAULT_WARP_PORT,
        ipv4Only: Boolean = true,
        mtu: Int = DEFAULT_MTU,
        dns: String = DEFAULT_DNS,
        profileName: String = "Cloudflare WARP (Ücretsiz)"
    ): Result<ParsedWireGuardMetadata> = withContext(Dispatchers.IO) {
        try {
            val keyPair = KeyPair()
            val privateKeyBase64 = keyPair.privateKey.toBase64()
            val publicKeyBase64 = keyPair.publicKey.toBase64()

            val payload = JSONObject().apply {
                put("key", publicKeyBase64)
                put("install_id", "")
                put("fcm_token", "")
                put("tos", ISO_FORMATTER.format(Instant.now()))
                put("model", "Android")
                put("serial_number", "0")
                put("locale", "tr_TR")
            }.toString()

            val request = Request.Builder()
                .url(REG_ENDPOINT)
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("User-Agent", "okhttp/3.12.1")
                .header("CF-Client-Version", "a-6.11-2158")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val responseJson = client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Cloudflare WARP kayıt hatası (HTTP ${response.code})")
                }
                bodyText
            }

            val configText = buildWarpConfigFromApiResponse(
                responseJson = responseJson,
                privateKeyBase64 = privateKeyBase64,
                preferredPort = customPort,
                ipv4Only = ipv4Only,
                mtu = mtu,
                dns = dns
            )
            WireGuardConfigHelper.parseAndValidate(
                rawConfig = configText,
                fallbackName = profileName
            )
        } catch (e: Exception) {
            Result.failure(
                IOException(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Ücretsiz WARP profili oluşturulamadı. İnternet bağlantınızı kontrol edin.",
                    e
                )
            )
        }
    }

    internal fun buildWarpConfigFromApiResponse(
        responseJson: String,
        privateKeyBase64: String,
        preferredPort: Int = DEFAULT_WARP_PORT,
        ipv4Only: Boolean = true,
        mtu: Int = DEFAULT_MTU,
        dns: String = DEFAULT_DNS
    ): String {
        val root = JSONObject(responseJson)
        val config = root.getJSONObject("config")

        val addressesObj = config.getJSONObject("interface").getJSONObject("addresses")
        val ipv4 = addressesObj.optString("v4").trim()
        val ipv6 = if (ipv4Only && ipv4.isNotEmpty()) "" else addressesObj.optString("v6").trim()
        if (ipv4.isEmpty() && ipv6.isEmpty()) {
            throw IOException("WARP yanıtında tünel IP adresi bulunamadı.")
        }

        val peers = config.getJSONArray("peers")
        if (peers.length() == 0) {
            throw IOException("WARP yanıtında sunucu (peer) bilgisi bulunamadı.")
        }
        val peer = peers.getJSONObject(0)
        val peerPublicKey = peer.getString("public_key").trim()
        val endpointObj = peer.getJSONObject("endpoint")

        val port = resolveEndpointPort(endpointObj, preferredPort)
        val rawV4 = endpointObj.optString("v4").trim()
        val rawHost = endpointObj.optString("host").trim()
        val endpointHost = when {
            rawV4.isNotEmpty() -> rawV4.substringBeforeLast(":")
            rawHost.isNotEmpty() -> rawHost.substringBeforeLast(":")
            else -> "engage.cloudflareclient.com"
        }
        val endpoint = "$endpointHost:$port"

        val addressList = buildWarpAddressList(ipv4, ipv6)
        return buildWarpConfig(
            privateKeyBase64 = privateKeyBase64,
            addressList = addressList,
            peerPublicKey = peerPublicKey,
            endpoint = endpoint,
            dns = dns,
            mtu = mtu,
            allowedIps = if (ipv4Only && ipv4.isNotEmpty()) "0.0.0.0/0" else "0.0.0.0/0, ::/0",
            persistentKeepalive = DEFAULT_KEEPALIVE
        )
    }

    internal fun buildWarpAddressList(ipv4: String, ipv6: String): String {
        return buildList {
            if (ipv4.isNotBlank()) {
                val clean = ipv4.trim()
                add(if (clean.contains('/')) clean else "$clean/32")
            }
            if (ipv6.isNotBlank()) {
                val clean = ipv6.trim()
                add(if (clean.contains('/')) clean else "$clean/128")
            }
        }.joinToString(", ")
    }

    internal fun buildWarpConfig(
        privateKeyBase64: String,
        addressList: String,
        peerPublicKey: String,
        endpoint: String,
        dns: String = DEFAULT_DNS,
        mtu: Int = DEFAULT_MTU,
        allowedIps: String = "0.0.0.0/0",
        persistentKeepalive: Int = DEFAULT_KEEPALIVE
    ): String {
        return buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = $privateKeyBase64")
            appendLine("Address = $addressList")
            appendLine("DNS = $dns")
            appendLine("MTU = $mtu")
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = $peerPublicKey")
            appendLine("AllowedIPs = $allowedIps")
            appendLine("Endpoint = $endpoint")
            appendLine("PersistentKeepalive = $persistentKeepalive")
        }.trim()
    }

    private fun resolveEndpointPort(endpointObj: JSONObject, preferredPort: Int): Int {
        val portsArray = endpointObj.optJSONArray("ports")
        if (portsArray != null && portsArray.length() > 0) {
            for (i in 0 until portsArray.length()) {
                val candidate = portsArray.optInt(i)
                if (candidate == preferredPort) return candidate
            }
            return portsArray.optInt(0, DEFAULT_WARP_PORT).takeIf { it > 0 } ?: DEFAULT_WARP_PORT
        }
        return preferredPort.takeIf { it > 0 } ?: DEFAULT_WARP_PORT
    }
}
