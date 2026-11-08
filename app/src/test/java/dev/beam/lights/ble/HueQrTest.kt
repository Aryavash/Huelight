package dev.beam.lights.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HueQrTest {
    private val code = "HUE:Z:A1B2C3D4E5F60718293A4B5C6D7E8F90 M:001788010AB3C4D5 D:F12 A:1234"

    @Test fun parsesFields() {
        val qr = HueQr.parse(code)!!
        assertEquals("001788010AB3C4D5", qr.zigbeeMac)
        assertEquals("B3C4D5", qr.macTail)
        assertEquals("B3:C4:D5", qr.prettyTail)
        assertEquals("A1B2C3D4E5F60718293A4B5C6D7E8F90", qr.fields["Z"])
    }

    @Test fun acceptsBareMac() {
        assertEquals("001788010AB3C4D5", HueQr.parse("00:17:88:01:0a:b3:c4:d5")!!.zigbeeMac)
    }

    @Test fun rejectsOtherCodes() {
        assertNull(HueQr.parse("https://example.com"))
        assertNull(HueQr.parse("HUE:I:123456")!!.zigbeeMac)
    }

    @Test fun matchesByAdvertisedFragmentEitherOrder() {
        val qr = HueQr.parse(code)!!
        fun light(addr: String, vararg payload: Int) =
            FoundLight(addr, "Hue", -50, false, listOf(payload.map { it.toByte() }.toByteArray()))
        assertTrue(light("11:22:33:44:55:66", 0x01, 0xB3, 0xC4, 0xD5, 0x00).matches(qr))
        assertTrue(light("11:22:33:44:55:66", 0xD5, 0xC4, 0xB3).matches(qr))
        assertTrue(light("AA:BB:CC:B3:C4:D5").matches(qr))
        assertFalse(light("11:22:33:44:55:66", 0xB3, 0xC4, 0x00).matches(qr))
    }
}
