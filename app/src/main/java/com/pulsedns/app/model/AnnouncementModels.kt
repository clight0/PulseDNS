package com.pulsedns.app.model

import java.util.Locale

enum class AnnouncementCategory(val id: String, val label: String) {
    DUYURU("duyuru", "Duyuru"),
    GUNCELLEME("guncelleme", "Güncelleme"),
    ETKINLIK("etkinlik", "Etkinlik"),
    ONEMLI("onemli", "Önemli");

    companion object {
        fun fromId(raw: String?): AnnouncementCategory {
            val clean = raw?.trim()?.lowercase(Locale.US)
            return entries.firstOrNull { it.id == clean } ?: DUYURU
        }
    }
}

data class AnnouncementMessage(
    val id: String,
    val title: String,
    val body: String,
    val category: AnnouncementCategory = AnnouncementCategory.DUYURU,
    val pinned: Boolean = false,
    val showPopup: Boolean = false,
    val author: String = "Admin",
    val createdAt: String = ""
)

data class UpdatePolicy(
    val enabled: Boolean = false,
    val version: String = "",
    val mandatory: Boolean = false,
    val note: String = ""
)

data class AnnouncementsBundle(
    val updatedAt: String = "",
    val updatePolicy: UpdatePolicy = UpdatePolicy(),
    val messages: List<AnnouncementMessage> = emptyList()
)

data class AppUpdateInfo(
    val hasUpdate: Boolean = false,
    val currentVersion: String = "",
    val targetVersion: String = "",
    val apkUrl: String = "",
    val note: String = "",
    val mandatory: Boolean = false
)

object SemverComparator {
    fun parse(value: String?): IntArray {
        val clean = (value ?: "")
            .trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
        val parts = clean.split(".")
        return IntArray(3) { idx ->
            parts.getOrNull(idx)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        }
    }

    fun compare(a: String?, b: String?): Int {
        val pa = parse(a)
        val pb = parse(b)
        for (i in 0..2) {
            if (pa[i] > pb[i]) return 1
            if (pa[i] < pb[i]) return -1
        }
        return 0
    }

    fun normalizeVersion(value: String?): String {
        val clean = (value ?: "")
            .trim()
            .removePrefix("v")
            .removePrefix("V")
        return clean
    }

    fun buildDirectApkUrl(repoSlug: String, version: String): String {
        val clean = normalizeVersion(version)
        return "https://github.com/$repoSlug/releases/download/v$clean/PulseDNS-v$clean.apk"
    }
}
