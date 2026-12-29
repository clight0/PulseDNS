package com.pulsedns.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemverComparatorTest {

    @Test
    fun comparesSemanticVersionsProperly() {
        assertEquals(1, SemverComparator.compare("1.2.0", "1.1.0"))
        assertEquals(1, SemverComparator.compare("v2.0.0", "1.9.9"))
        assertEquals(0, SemverComparator.compare("v1.2.0", "1.2.0"))
        assertEquals(-1, SemverComparator.compare("1.1.0-debug", "1.2.0"))
        assertTrue(SemverComparator.compare("1.2.1", "1.2.0") > 0)
    }

    @Test
    fun buildsDirectApkUrl() {
        assertEquals(
            "https://github.com/clight0/PulseDNS/releases/download/v1.2.0/PulseDNS-v1.2.0.apk",
            SemverComparator.buildDirectApkUrl("clight0/PulseDNS", "v1.2.0")
        )
    }

    @Test
    fun resolvesAnnouncementCategories() {
        assertEquals(AnnouncementCategory.GUNCELLEME, AnnouncementCategory.fromId("guncelleme"))
        assertEquals(AnnouncementCategory.ONEMLI, AnnouncementCategory.fromId("ONEMLI"))
        assertEquals(AnnouncementCategory.ETKINLIK, AnnouncementCategory.fromId("etkinlik"))
        assertEquals(AnnouncementCategory.DUYURU, AnnouncementCategory.fromId("unknown"))
    }
}
