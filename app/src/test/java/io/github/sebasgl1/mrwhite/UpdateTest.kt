package io.github.sebasgl1.mrwhite

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateTest {
    @Test
    fun leeUpdateJson() {
        val i = UpdateInfo.parse(
            """{"versionCode": 9, "versionName": "0.8.0", "notes": "• Algo",
               "apk": {"url": "https://x/mr-white.apk", "size": 1200000, "sha256": "ABC"}}"""
        )
        assertEquals(9L, i.versionCode)
        assertEquals("0.8.0", i.versionName)
        assertEquals("• Algo", i.notes)
        assertEquals("https://x/mr-white.apk", i.apkUrl)
        assertEquals(1_200_000L, i.apkSize)
        assertEquals("abc", i.apkSha)
    }
}
