package ru.munchkin.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlHelperTest {

    @Test
    fun normalizesBareLanIpWithDefaultPort() {
        val target = UrlHelper.parseTarget("192.168.0.110")
        assertEquals("http://192.168.0.110:8000", target?.baseUrl)
        assertEquals("http://192.168.0.110:8000/mobile", target?.mobileUrl)
        assertNull(target?.roomCode)
    }

    @Test
    fun normalizesRootRoomLinkToMobileRoute() {
        val target = UrlHelper.parseTarget("http://192.168.0.110:8000/?room=dscd")
        assertEquals("http://192.168.0.110:8000", target?.baseUrl)
        assertEquals("DSCD", target?.roomCode)
        assertEquals("http://192.168.0.110:8000/mobile?room=DSCD", target?.mobileUrl)
    }

    @Test
    fun preservesHttpsOnlineTunnelAndAppliesRoomOverride() {
        val target = UrlHelper.parseTarget("https://munchkin-table.trycloudflare.com", "ab12")
        assertEquals("https://munchkin-table.trycloudflare.com", target?.baseUrl)
        assertEquals("AB12", target?.roomCode)
        assertEquals("https://munchkin-table.trycloudflare.com/mobile?room=AB12", target?.mobileUrl)
    }

    @Test
    fun rejectsUnsafeOrEmptySchemes() {
        assertNull(UrlHelper.parseTarget(""))
        assertNull(UrlHelper.parseTarget("   "))
        assertNull(UrlHelper.parseTarget("javascript:alert(1)"))
        assertNull(UrlHelper.parseTarget("file:///etc/passwd"))
    }

    @Test
    fun checksSameOriginCorrectly() {
        assertTrue(
            UrlHelper.isSameOrigin(
                "http://192.168.0.110:8000/mobile?room=ABCD",
                "http://192.168.0.110:8000",
            ),
        )
        assertFalse(
            UrlHelper.isSameOrigin(
                "https://github.com/example/munchkin",
                "http://192.168.0.110:8000",
            ),
        )
    }
}
