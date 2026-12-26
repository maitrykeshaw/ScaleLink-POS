package com.example.data

import java.io.ByteArrayOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

object ScaleProtocol {

    private val weightRegex = Regex("""([+-]?\s*\d+(?:\.\d+)?)""")
    private val unitRegex = Regex("""\b(kg|g|lb|lbs|oz)\b""", RegexOption.IGNORE_CASE)

    fun formatWeightNumber(
        value: Double,
        decimals: Int,
        paddedWidth: Int? = null,
    ): String {
        val pattern = buildString {
            append("0")
            if (decimals > 0) {
                append('.')
                repeat(decimals) { append('0') }
            }
        }
        val df = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
        val raw = df.format(abs(value))
        return if (paddedWidth != null && raw.length < paddedWidth) {
            raw.padStart(paddedWidth, '0')
        } else {
            raw
        }
    }

    fun formatFrame(
        weight: Double,
        unit: ScaleUnit,
        isStable: Boolean,
        weightMode: WeightMode,
        preset: ProtocolPreset,
        customTemplate: String,
    ): ByteArray {
        val template = if (preset == ProtocolPreset.CUSTOM) customTemplate else preset.template
        return renderTemplate(
            template = template,
            weight = weight,
            unit = unit,
            isStable = isStable,
            weightMode = weightMode,
        )
    }

    fun formatHidPayload(
        weight: Double,
        unit: ScaleUnit,
        includeUnit: Boolean,
        suffix: HidSuffix,
    ): String {
        val sign = if (weight < -0.00001) "-" else ""
        val num = formatWeightNumber(weight, unit.defaultDecimals)
        val unitPart = if (includeUnit) " ${unit.symbol}" else ""
        return "$sign$num$unitPart${suffix.textSuffix}"
    }

    fun renderTemplate(
        template: String,
        weight: Double,
        unit: ScaleUnit,
        isStable: Boolean,
        weightMode: WeightMode,
    ): ByteArray {
        val isNegative = weight < -0.00001
        val sign = if (isNegative) "-" else "+"
        val weightPlain = formatWeightNumber(weight, unit.defaultDecimals)
        val paddedLength = if (unit == ScaleUnit.G) 7 else 7
        val weightPadded = formatWeightNumber(weight, unit.defaultDecimals, paddedWidth = paddedLength)
        val status = if (isStable) "ST" else "US"
        val statusShort = if (isStable) "S" else "U"

        val unitCap = unit.symbol.replaceFirstChar { it.uppercaseChar() }

        val expanded = template
            .replace("{status_short}", statusShort)
            .replace("{status}", status)
            .replace("{mode}", weightMode.code)
            .replace("{sign}", sign)
            .replace("{weight_padded}", weightPadded)
            .replace("{weight}", if (isNegative) "-$weightPlain" else weightPlain)
            .replace("{Unit}", unitCap)
            .replace("{unit}", unit.symbol)
            .replace("{crlf}", "\r\n")
            .replace("{cr}", "\r")
            .replace("{lf}", "\n")
            .replace("{tab}", "\t")
            .replace("{stx}", "\u0002")
            .replace("{etx}", "\u0003")
            .replace("{enq}", "\u0005")
            .replace("{ack}", "\u0006")

        return parseEscapedStringToBytes(expanded)
    }

    /**
     * Parses literal escapes like \r, \n, \t, and \xHH into exact raw bytes.
     */
    fun parseEscapedStringToBytes(input: String): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                when (input[i + 1]) {
                    'r' -> { out.write(0x0D); i += 2 }
                    'n' -> { out.write(0x0A); i += 2 }
                    't' -> { out.write(0x09); i += 2 }
                    '\\' -> { out.write('\\'.code); i += 2 }
                    'x', 'X' -> {
                        if (i + 3 < input.length) {
                            val hex = input.substring(i + 2, i + 4)
                            val parsed = hex.toIntOrNull(16)
                            if (parsed != null) {
                                out.write(parsed)
                                i += 4
                            } else {
                                out.write(ch.code)
                                i++
                            }
                        } else {
                            out.write(ch.code)
                            i++
                        }
                    }
                    else -> {
                        out.write(ch.code)
                        i++
                    }
                }
            } else {
                val b = ch.toString().toByteArray(Charsets.ISO_8859_1)
                out.write(b)
                i++
            }
        }
        return out.toByteArray()
    }

    fun parseHexStringToBytes(hex: String): ByteArray? {
        val clean = hex.replace("0x", "", ignoreCase = true)
            .replace(Regex("[\\s,:-]+"), "")
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        return try {
            ByteArray(clean.length / 2) { idx ->
                clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    /**
     * Converts raw bytes into a human-readable string revealing control bytes.
     */
    fun toVisibleAscii(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            when (val code = b.toInt() and 0xFF) {
                0x02 -> sb.append("<STX>")
                0x03 -> sb.append("<ETX>")
                0x04 -> sb.append("<EOT>")
                0x05 -> sb.append("<ENQ>")
                0x06 -> sb.append("<ACK>")
                0x09 -> sb.append("<TAB>")
                0x0A -> sb.append("␊")
                0x0D -> sb.append("␍")
                0x15 -> sb.append("<NAK>")
                in 0x20..0x7E -> sb.append(code.toChar())
                else -> sb.append("<%02X>".format(code))
            }
        }
        return sb.toString()
    }

    fun toHexString(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    fun matchesPollTrigger(incoming: ByteArray, triggersCsv: String): Boolean {
        if (incoming.isEmpty()) return false
        val rawAscii = String(incoming, Charsets.ISO_8859_1).trim().uppercase(Locale.US)
        val hasEnq = incoming.any { (it.toInt() and 0xFF) == 0x05 }

        val tokens = triggersCsv.split(',')
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotEmpty() }

        return tokens.any { token ->
            when (token) {
                "ENQ", "0X05" -> hasEnq
                else -> rawAscii == token || rawAscii.endsWith(token) || rawAscii.startsWith(token)
            }
        }
    }

    fun parseIncomingWeight(
        bytes: ByteArray,
        timestamp: String,
        source: String,
    ): ParsedWeight? {
        val text = String(bytes, Charsets.ISO_8859_1)
        val clean = text.replace(Regex("[\\x00-\\x1F]"), " ").trim()
        if (clean.isEmpty()) return null

        val match = weightRegex.find(clean) ?: return null
        val normalizedNum = match.value.replace(" ", "")
        val unitMatch = unitRegex.find(clean)?.value?.lowercase(Locale.US)
            ?.replace("lbs", "lb")

        val upper = clean.uppercase(Locale.US)
        val isStable = when {
            upper.startsWith("ST") || upper.contains("ST,") || upper.startsWith("S ") -> true
            upper.startsWith("US") || upper.contains("US,") || upper.startsWith("U ") || upper.startsWith("D ") -> false
            else -> null
        }

        return ParsedWeight(
            rawText = toVisibleAscii(bytes),
            weightValue = normalizedNum,
            unit = unitMatch,
            isStable = isStable,
            timestamp = timestamp,
            source = source,
        )
    }

    val templateTokens = listOf(
        "{status}" to "ST / US",
        "{status_short}" to "S / U",
        "{mode}" to "GS / NT",
        "{sign}" to "+ / -",
        "{weight}" to "1.000",
        "{weight_padded}" to "001.000",
        "{unit}" to "kg / g",
        "{Unit}" to "Kg / G",
        "{crlf}" to "\\r\\n",
        "{cr}" to "\\r",
        "{lf}" to "\\n",
        "{stx}" to "0x02",
        "{etx}" to "0x03",
        "{enq}" to "0x05",
        "{tab}" to "\\t",
    )
}
