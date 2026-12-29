package com.pulsedns.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pulsedns.app.BuildConfig
import com.pulsedns.app.model.AnnouncementCategory
import com.pulsedns.app.model.AnnouncementMessage
import com.pulsedns.app.model.AnnouncementsBundle
import com.pulsedns.app.model.AppUpdateInfo
import com.pulsedns.app.model.SemverComparator
import com.pulsedns.app.model.UpdatePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit

private val Context.adminDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulsedns_admin_prefs")

data class AnnouncementsLocalState(
    val bundle: AnnouncementsBundle = AnnouncementsBundle(),
    val seenIds: Set<String> = emptySet(),
    val isAdminAuthenticated: Boolean = false
)

sealed interface AdminOpResult<out T> {
    data class Success<T>(val data: T) : AdminOpResult<T>
    data class Error(val message: String) : AdminOpResult<Nothing>
}

/**
 * Mirrors the GitHub-backed announcement board and admin panel architecture from clight0/acik-artirma.
 * Public reads use raw.githubusercontent.com (no API rate limit), while admin writes use the
 * user's own GitHub Personal Access Token stored ONLY locally on the device.
 */
class AnnouncementsRepository(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    val localStateFlow: Flow<AnnouncementsLocalState> = context.adminDataStore.data.map { prefs ->
        val cachedJson = prefs[KEY_CACHED_BUNDLE_JSON].orEmpty()
        val seenRaw = prefs[KEY_SEEN_IDS_JSON] ?: "[]"
        val hasToken = !prefs[KEY_ADMIN_TOKEN].isNullOrBlank()

        AnnouncementsLocalState(
            bundle = decodeBundle(cachedJson),
            seenIds = decodeSeenIds(seenRaw),
            isAdminAuthenticated = hasToken
        )
    }

    suspend fun getAdminToken(): String? {
        return context.adminDataStore.data.first()[KEY_ADMIN_TOKEN]?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun getSeenIds(): Set<String> {
        val raw = context.adminDataStore.data.first()[KEY_SEEN_IDS_JSON] ?: "[]"
        return decodeSeenIds(raw)
    }

    suspend fun clearAdminToken() {
        context.adminDataStore.edit { prefs ->
            prefs.remove(KEY_ADMIN_TOKEN)
        }
    }

    suspend fun markMessagesSeen(messages: List<AnnouncementMessage>) {
        if (messages.isEmpty()) return
        context.adminDataStore.edit { prefs ->
            val current = decodeSeenIds(prefs[KEY_SEEN_IDS_JSON] ?: "[]").toMutableSet()
            messages.forEach { if (it.id.isNotBlank()) current.add(it.id) }
            val trimmed = current.toList().takeLast(120)
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            prefs[KEY_SEEN_IDS_JSON] = arr.toString()
        }
    }

    suspend fun fetchPublicAnnouncements(): AdminOpResult<AnnouncementsBundle> =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://raw.githubusercontent.com/$REPO_SLUG/main/$FILE_PATH?t=${System.currentTimeMillis()}"
                val req = Request.Builder()
                    .url(url)
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()

                val bodyText = client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        throw IOException("Duyurular alınamadı (HTTP ${res.code})")
                    }
                    res.body?.string().orEmpty()
                }
                val bundle = decodeBundle(bodyText)
                saveCachedBundle(bundle)
                AdminOpResult.Success(bundle)
            } catch (e: Exception) {
                AdminOpResult.Error(e.message ?: "Duyurular yüklenemedi.")
            }
        }

    suspend fun checkForControlledUpdate(bundle: AnnouncementsBundle): AppUpdateInfo =
        withContext(Dispatchers.IO) {
            val currentVer = BuildConfig.VERSION_NAME
            val policy = bundle.updatePolicy
            if (!policy.enabled || policy.version.isBlank()) {
                return@withContext AppUpdateInfo(hasUpdate = false, currentVersion = currentVer)
            }

            val targetVer = SemverComparator.normalizeVersion(policy.version)
            val hasUpdate = SemverComparator.compare(targetVer, currentVer) > 0
            if (!hasUpdate) {
                return@withContext AppUpdateInfo(hasUpdate = false, currentVersion = currentVer)
            }

            var apkUrl = SemverComparator.buildDirectApkUrl(REPO_SLUG, targetVer)
            try {
                val releaseUrl = "https://api.github.com/repos/$REPO_SLUG/releases/tags/v$targetVer"
                val req = Request.Builder()
                    .url(releaseUrl)
                    .header("Accept", "application/vnd.github+json")
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val json = JSONObject(res.body?.string().orEmpty())
                        val assets = json.optJSONArray("assets")
                        if (assets != null) {
                            var fallbackApk: String? = null
                            for (i in 0 until assets.length()) {
                                val asset = assets.optJSONObject(i) ?: continue
                                val name = asset.optString("name")
                                val dlUrl = asset.optString("browser_download_url")
                                if (name.endsWith(".apk", ignoreCase = true) && dlUrl.isNotBlank()) {
                                    if (name == "PulseDNS-v$targetVer.apk") {
                                        apkUrl = dlUrl
                                        break
                                    }
                                    if (fallbackApk == null) fallbackApk = dlUrl
                                }
                            }
                            if (apkUrl == SemverComparator.buildDirectApkUrl(REPO_SLUG, targetVer) && fallbackApk != null) {
                                apkUrl = fallbackApk
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep direct constructed URL fallback
            }

            AppUpdateInfo(
                hasUpdate = true,
                currentVersion = currentVer,
                targetVersion = targetVer,
                apkUrl = apkUrl,
                note = policy.note,
                mandatory = policy.mandatory
            )
        }

    suspend fun fetchLatestReleaseVersion(): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$REPO_SLUG/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val json = JSONObject(res.body?.string().orEmpty())
                SemverComparator.normalizeVersion(json.optString("tag_name"))
                    .takeIf { it.isNotEmpty() }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun verifyAndSaveAdminToken(rawToken: String): AdminOpResult<Unit> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim()
            if (token.isEmpty()) {
                return@withContext AdminOpResult.Error("Lütfen GitHub erişim anahtarınızı girin.")
            }

            try {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$REPO_SLUG")
                    .header("Accept", "application/vnd.github+json")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

                client.newCall(req).execute().use { res ->
                    if (res.code == 401) {
                        return@withContext AdminOpResult.Error("Token geçersiz veya süresi dolmuş (HTTP 401).")
                    }
                    if (!res.isSuccessful) {
                        return@withContext AdminOpResult.Error("Yetki doğrulanamadı (HTTP ${res.code}).")
                    }
                    val json = JSONObject(res.body?.string().orEmpty())
                    val canPush = json.optJSONObject("permissions")?.optBoolean("push", false) == true
                    if (!canPush) {
                        return@withContext AdminOpResult.Error(
                            "Bu anahtarın depoya yazma (Contents: Read & Write) yetkisi yok."
                        )
                    }
                }

                context.adminDataStore.edit { prefs ->
                    prefs[KEY_ADMIN_TOKEN] = token
                }
                AdminOpResult.Success(Unit)
            } catch (e: Exception) {
                AdminOpResult.Error("Bağlantı hatası: ${e.message ?: "Doğrulama başarısız."}")
            }
        }

    suspend fun publishAdminMessage(
        title: String,
        body: String,
        category: AnnouncementCategory,
        pinned: Boolean,
        showPopup: Boolean
    ): AdminOpResult<AnnouncementsBundle> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext AdminOpResult.Error("Lütfen bir başlık girin.")
        }
        if (cleanBody.isEmpty()) {
            return@withContext AdminOpResult.Error("Lütfen mesaj içeriğini yazın.")
        }

        val token = getAdminToken()
            ?: return@withContext AdminOpResult.Error("Önce yönetici girişi yapın.")

        val current = fetchRepoFileForWrite(token)
        if (current is AdminOpResult.Error) return@withContext current
        val (sha, existingBundle) = (current as AdminOpResult.Success).data

        val nowMs = System.currentTimeMillis()
        val newMsg = AnnouncementMessage(
            id = "msg-$nowMs",
            title = cleanTitle,
            body = cleanBody,
            category = category,
            pinned = pinned,
            showPopup = showPopup,
            author = "Admin",
            createdAt = Instant.ofEpochMilli(nowMs).toString()
        )
        val nextBundle = existingBundle.copy(
            updatedAt = Instant.ofEpochMilli(nowMs).toString(),
            messages = listOf(newMsg) + existingBundle.messages
        )

        val commitResult = putRepoFile(
            token = token,
            sha = sha,
            bundle = nextBundle,
            commitMessage = "chore(duyuru): $cleanTitle"
        )
        if (commitResult is AdminOpResult.Error) return@withContext commitResult

        saveCachedBundle(nextBundle)
        markMessagesSeen(nextBundle.messages)
        AdminOpResult.Success(nextBundle)
    }

    suspend fun deleteAdminMessage(messageId: String): AdminOpResult<AnnouncementsBundle> =
        withContext(Dispatchers.IO) {
            val token = getAdminToken()
                ?: return@withContext AdminOpResult.Error("Önce yönetici girişi yapın.")

            val current = fetchRepoFileForWrite(token)
            if (current is AdminOpResult.Error) return@withContext current
            val (sha, existingBundle) = (current as AdminOpResult.Success).data

            val nextMessages = existingBundle.messages.filterNot { it.id == messageId }
            val nextBundle = existingBundle.copy(
                updatedAt = Instant.now().toString(),
                messages = nextMessages
            )

            val commitResult = putRepoFile(
                token = token,
                sha = sha,
                bundle = nextBundle,
                commitMessage = "chore(duyuru): mesaj silindi (${messageId.take(24)})"
            )
            if (commitResult is AdminOpResult.Error) return@withContext commitResult

            saveCachedBundle(nextBundle)
            AdminOpResult.Success(nextBundle)
        }

    suspend fun saveAdminUpdatePolicy(
        enabled: Boolean,
        version: String,
        mandatory: Boolean,
        note: String
    ): AdminOpResult<AnnouncementsBundle> = withContext(Dispatchers.IO) {
        val token = getAdminToken()
            ?: return@withContext AdminOpResult.Error("Önce yönetici girişi yapın.")

        val cleanVersion = SemverComparator.normalizeVersion(version)
        if (enabled && cleanVersion.isEmpty()) {
            return@withContext AdminOpResult.Error(
                "Lütfen bildirim gönderilecek sürüm numarasını girin (ör. 1.2.0)."
            )
        }

        val current = fetchRepoFileForWrite(token)
        if (current is AdminOpResult.Error) return@withContext current
        val (sha, existingBundle) = (current as AdminOpResult.Success).data

        val nextPolicy = UpdatePolicy(
            enabled = enabled,
            version = cleanVersion,
            mandatory = mandatory,
            note = note.trim()
        )
        val nextBundle = existingBundle.copy(
            updatedAt = Instant.now().toString(),
            updatePolicy = nextPolicy
        )

        val commitMsg = if (enabled) {
            "chore(duyuru): güncelleme bildirimi açıldı (v$cleanVersion)"
        } else {
            "chore(duyuru): güncelleme bildirimi kapatıldı"
        }

        val commitResult = putRepoFile(
            token = token,
            sha = sha,
            bundle = nextBundle,
            commitMessage = commitMsg
        )
        if (commitResult is AdminOpResult.Error) return@withContext commitResult

        saveCachedBundle(nextBundle)
        AdminOpResult.Success(nextBundle)
    }

    private fun fetchRepoFileForWrite(token: String): AdminOpResult<Pair<String?, AnnouncementsBundle>> {
        return try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$REPO_SLUG/contents/$FILE_PATH?ref=main")
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(req).execute().use { res ->
                if (res.code == 404) {
                    return AdminOpResult.Success(null to AnnouncementsBundle())
                }
                if (!res.isSuccessful) {
                    return AdminOpResult.Error("Depo dosyası okunamadı (HTTP ${res.code}).")
                }
                val json = JSONObject(res.body?.string().orEmpty())
                val sha = json.optString("sha").takeIf { it.isNotBlank() }
                val base64Content = json.optString("content").replace("\n", "").replace("\r", "")
                val decoded = String(Base64.getDecoder().decode(base64Content), Charsets.UTF_8)
                AdminOpResult.Success(sha to decodeBundle(decoded))
            }
        } catch (e: Exception) {
            AdminOpResult.Error("Bağlantı hatası: ${e.message ?: "Depo okunamadı."}")
        }
    }

    private fun putRepoFile(
        token: String,
        sha: String?,
        bundle: AnnouncementsBundle,
        commitMessage: String
    ): AdminOpResult<Unit> {
        return try {
            val jsonText = encodeBundle(bundle) + "\n"
            val contentBase64 = Base64.getEncoder().encodeToString(jsonText.toByteArray(Charsets.UTF_8))

            val payload = JSONObject().apply {
                put("message", commitMessage)
                put("content", contentBase64)
                put("branch", "main")
                if (!sha.isNullOrBlank()) {
                    put("sha", sha)
                }
            }.toString()

            val req = Request.Builder()
                .url("https://api.github.com/repos/$REPO_SLUG/contents/$FILE_PATH")
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .put(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return AdminOpResult.Error(
                        "GitHub'a kaydedilemedi (HTTP ${res.code}). Token yetkilerini kontrol edin."
                    )
                }
                AdminOpResult.Success(Unit)
            }
        } catch (e: Exception) {
            AdminOpResult.Error("Bağlantı hatası: ${e.message ?: "Kaydetme başarısız."}")
        }
    }

    private suspend fun saveCachedBundle(bundle: AnnouncementsBundle) {
        context.adminDataStore.edit { prefs ->
            prefs[KEY_CACHED_BUNDLE_JSON] = encodeBundle(bundle)
        }
    }

    companion object {
        const val REPO_SLUG = "clight0/PulseDNS"
        private const val FILE_PATH = "announcements.json"
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()

        private val KEY_CACHED_BUNDLE_JSON = stringPreferencesKey("announcements_cache_json")
        private val KEY_SEEN_IDS_JSON = stringPreferencesKey("announcements_seen_ids")
        private val KEY_ADMIN_TOKEN = stringPreferencesKey("admin_github_pat")

        internal fun encodeBundle(bundle: AnnouncementsBundle): String {
            val policyObj = JSONObject().apply {
                put("enabled", bundle.updatePolicy.enabled)
                put("version", bundle.updatePolicy.version)
                put("mandatory", bundle.updatePolicy.mandatory)
                put("note", bundle.updatePolicy.note)
            }
            val msgsArr = JSONArray()
            for (msg in bundle.messages) {
                msgsArr.put(
                    JSONObject().apply {
                        put("id", msg.id)
                        put("title", msg.title)
                        put("body", msg.body)
                        put("category", msg.category.id)
                        put("pinned", msg.pinned)
                        put("showPopup", msg.showPopup)
                        put("author", msg.author)
                        put("createdAt", msg.createdAt)
                    }
                )
            }
            return JSONObject().apply {
                put("updatedAt", bundle.updatedAt)
                put("updatePolicy", policyObj)
                put("messages", msgsArr)
            }.toString(2).replace("\\/", "/")
        }

        internal fun decodeBundle(rawJson: String): AnnouncementsBundle {
            if (rawJson.isBlank()) return AnnouncementsBundle()
            return try {
                val root = JSONObject(rawJson)
                val policyObj = root.optJSONObject("updatePolicy")
                val policy = if (policyObj != null) {
                    UpdatePolicy(
                        enabled = policyObj.optBoolean("enabled", false),
                        version = policyObj.optString("version", ""),
                        mandatory = policyObj.optBoolean("mandatory", false),
                        note = policyObj.optString("note", "")
                    )
                } else {
                    UpdatePolicy()
                }

                val msgsArr = root.optJSONArray("messages")
                val list = mutableListOf<AnnouncementMessage>()
                if (msgsArr != null) {
                    for (i in 0 until msgsArr.length()) {
                        val obj = msgsArr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val title = obj.optString("title")
                        val body = obj.optString("body")
                        if (id.isBlank() || (title.isBlank() && body.isBlank())) continue
                        list.add(
                            AnnouncementMessage(
                                id = id,
                                title = title,
                                body = body,
                                category = AnnouncementCategory.fromId(obj.optString("category")),
                                pinned = obj.optBoolean("pinned", false),
                                showPopup = obj.optBoolean("showPopup", false),
                                author = obj.optString("author", "Admin"),
                                createdAt = obj.optString("createdAt", "")
                            )
                        )
                    }
                }
                val sorted = list.sortedWith(
                    compareByDescending<AnnouncementMessage> { it.pinned }
                        .thenByDescending { it.createdAt }
                )

                AnnouncementsBundle(
                    updatedAt = root.optString("updatedAt", ""),
                    updatePolicy = policy,
                    messages = sorted
                )
            } catch (_: Exception) {
                AnnouncementsBundle()
            }
        }

        private fun decodeSeenIds(rawJson: String): Set<String> {
            return try {
                val arr = JSONArray(rawJson)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            } catch (_: Exception) {
                emptySet()
            }
        }
    }
}
