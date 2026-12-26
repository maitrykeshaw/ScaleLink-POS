package com.example

import com.example.data.ProtocolPreset
import com.example.data.ScaleProtocol
import com.example.data.ScaleUnit
import com.example.data.WeightMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleProtocolTest {

    @Test
    fun formatCasFrame_matchesStandardFormat() {
        val bytes = ScaleProtocol.formatFrame(
            weight = 1.0,
            unit = ScaleUnit.KG,
            isStable = true,
            weightMode = WeightMode.GROSS,
            preset = ProtocolPreset.CAS,
            customTemplate = "",
        )
        assertEquals("ST,GS,+ 001.000kg\r\n", String(bytes, Charsets.ISO_8859_1))
    }

    @Test
    fun formatSignedKgFrame_matchesCapturedFormat() {
        val bytes = ScaleProtocol.formatFrame(
            weight = 20.135,
            unit = ScaleUnit.KG,
            isStable = true,
            weightMode = WeightMode.GROSS,
            preset = ProtocolPreset.SIGNED_KG,
            customTemplate = "",
        )
        assertEquals("+020.135 Kg\r\n", String(bytes, Charsets.ISO_8859_1))
    }

    @Test
    fun formatCustomTemplate_parsesHexAndControlEscapes() {
        val bytes = ScaleProtocol.formatFrame(
            weight = 2.5,
            unit = ScaleUnit.KG,
            isStable = false,
            weightMode = WeightMode.NET,
            preset = ProtocolPreset.CUSTOM,
            customTemplate = "\\x02{status},{mode},{weight}{unit}\\x0D\\x0A",
        )
        assertEquals("\u0002US,NT,2.500kg\r\n", String(bytes, Charsets.ISO_8859_1))
    }

    @Test
    fun parseHexString_handlesSpacesAndDelimiters() {
        val parsed = ScaleProtocol.parseHexStringToBytes("02 57 0D")
        assertArrayEquals(byteArrayOf(0x02, 0x57, 0x0D), parsed)
    }

    @Test
    fun matchesPollTrigger_detectsAsciiAndEnq() {
        assertTrue(ScaleProtocol.matchesPollTrigger("W\r\n".toByteArray(), "W,P,SI,ENQ"))
        assertTrue(ScaleProtocol.matchesPollTrigger(byteArrayOf(0x05), "W,P,SI,ENQ"))
        assertFalse(ScaleProtocol.matchesPollTrigger("HELLO\r\n".toByteArray(), "W,P,SI,ENQ"))
    }

    @Test
    fun parseIncomingWeight_extractsValueUnitAndStability() {
        val parsed = ScaleProtocol.parseIncomingWeight(
            bytes = "ST,GS,+ 001.250 kg\r\n".toByteArray(Charsets.ISO_8859_1),
            timestamp = "12:00:00.000",
            source = "Wi-Fi",
        )
        assertNotNull(parsed)
        assertEquals("+001.250", parsed?.weightValue)
        assertEquals("kg", parsed?.unit)
        assertEquals(true, parsed?.isStable)
    }
}
