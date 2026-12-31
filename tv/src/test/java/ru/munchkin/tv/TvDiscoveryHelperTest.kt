package ru.munchkin.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvDiscoveryHelperTest {

    @Test
    fun buildsBigScreenUrlFromBareLanIp() {
        assertEquals(
            "http://192.168.0.110:8000/?room=WA24&screen=1",
            TvDiscoveryHelper.buildBigScreenUrl("192.168.0.110", "wa24"),
        )
    }

    @Test
    fun rejectsUnsafeSchemesAndEmptyRoom() {
        assertNull(TvDiscoveryHelper.normalizeBaseUrl("javascript:alert(1)"))
        assertNull(TvDiscoveryHelper.buildBigScreenUrl("192.168.0.110", "   "))
    }

    @Test
    fun parsesActiveRoomsFromApiInfoJson() {
        val sample = """
            {"network":{"lan_ip":"192.168.0.110"},"active_rooms":[
              {"code":"WA24","mode":"lan","phase":"combat","players":3,"max_players":6},
              {"code":"6LQL","mode":"lan","phase":"lobby","players":1,"max_players":6}
            ]}
        """.trimIndent()
        val rooms = TvDiscoveryHelper.parseActiveRooms(sample)
        assertEquals(2, rooms.size)
        assertEquals("WA24", rooms[0].code)
        assertEquals("combat", rooms[0].phase)
        assertEquals(3, rooms[0].players)
        assertEquals("6LQL", rooms[1].code)
    }

    @Test
    fun extractsSubnetPrefix() {
        assertEquals("192.168.0.", TvDiscoveryHelper.subnetPrefix("192.168.0.115"))
        assertNull(TvDiscoveryHelper.subnetPrefix("not-an-ip"))
    }
}
