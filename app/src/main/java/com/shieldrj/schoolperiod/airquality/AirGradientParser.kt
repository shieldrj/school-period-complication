package com.shieldrj.schoolperiod.airquality

import java.time.Instant
import kotlin.math.roundToInt

/**
 * Pure-Kotlin parser for AirGradient Cloud API `/public/api/v1/locations/measures/current`
 * JSON responses. Implemented without org.json or third-party JSON libraries so it runs
 * identically in Android runtime and plain JVM unit tests with zero extra APK dependencies.
 */
object AirGradientParser {

    fun parseCurrentMeasures(
        jsonBody: String,
        preferredSerialNo: String = "",
        fetchedAtEpochMillis: Long
    ): AirQualityReading? {
        val root = runCatching { MinimalJsonParser(jsonBody).parseValue() }.getOrNull() ?: return null

        val items: List<Map<String, Any?>> = when (root) {
            is List<*> -> root.mapNotNull { it as? Map<String, Any?> }
            is Map<*, *> -> listOf(root as Map<String, Any?>)
            else -> emptyList()
        }
        if (items.isEmpty()) return null

        val selected = selectLocation(items, preferredSerialNo.trim()) ?: return null

        // Prefer calibrated PM2.5 (`pm02_corrected` on Cloud API, `pm02Compensated` on Local API),
        // falling back to raw `pm02` if no correction field is present.
        val pm25Raw = selected.doubleValue("pm02")
        val pm25Calibrated = selected.doubleValue("pm02_corrected")
            ?: selected.doubleValue("pm02Compensated")
            ?: pm25Raw
            ?: return null

        val co2 = selected.intValue("rco2_corrected") ?: selected.intValue("rco2")
        val tempC = selected.doubleValue("atmp_corrected")
            ?: selected.doubleValue("atmpCompensated")
            ?: selected.doubleValue("atmp")
        val rhum = selected.intValue("rhum_corrected")
            ?: selected.intValue("rhumCompensated")
            ?: selected.intValue("rhum")
        val tvocIndex = selected.intValue("tvocIndex")
        val noxIndex = selected.intValue("noxIndex")
        val locationName = selected.stringValue("locationName")?.takeIf { it.isNotBlank() }
        val serialNo = selected.stringValue("serialno")?.takeIf { it.isNotBlank() }
        val measuredAt = selected.stringValue("timestamp")?.let { ts ->
            runCatching { Instant.parse(ts).toEpochMilli() }.getOrNull()
        }

        return AirQualityReading(
            locationName = locationName,
            serialNo = serialNo,
            pm25Calibrated = pm25Calibrated,
            pm25Raw = pm25Raw,
            co2Ppm = co2,
            tempCelsius = tempC,
            humidityPercent = rhum,
            tvocIndex = tvocIndex,
            noxIndex = noxIndex,
            measuredAtEpochMillis = measuredAt,
            fetchedAtEpochMillis = fetchedAtEpochMillis
        )
    }

    private fun selectLocation(
        items: List<Map<String, Any?>>,
        preferredSerialNo: String
    ): Map<String, Any?>? {
        if (preferredSerialNo.isNotEmpty()) {
            items.firstOrNull {
                it.stringValue("serialno")?.equals(preferredSerialNo, ignoreCase = true) == true
            }?.let { return it }
        }
        // Prefer an indoor monitor with PM2.5 data, otherwise first monitor with PM2.5 data.
        return items.firstOrNull {
            it.stringValue("locationType")?.equals("indoor", ignoreCase = true) == true &&
                hasPm25(it)
        } ?: items.firstOrNull { hasPm25(it) }
    }

    private fun hasPm25(map: Map<String, Any?>): Boolean =
        map.doubleValue("pm02_corrected") != null ||
            map.doubleValue("pm02Compensated") != null ||
            map.doubleValue("pm02") != null

    private fun Map<String, Any?>.stringValue(key: String): String? = this[key] as? String

    private fun Map<String, Any?>.doubleValue(key: String): Double? = when (val v = this[key]) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull()
        else -> null
    }

    private fun Map<String, Any?>.intValue(key: String): Int? = when (val v = this[key]) {
        is Number -> v.toDouble().roundToInt()
        is String -> v.toDoubleOrNull()?.roundToInt()
        else -> null
    }
}

/**
 * Small RFC 8259 JSON recursive-descent parser for JVM + Android without external dependencies.
 */
private class MinimalJsonParser(private val text: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= text.length) error("Unexpected end of JSON")
        return when (val ch = text[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected char '$ch' at $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        pos++ // '{'
        val result = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (pos < text.length && text[pos] == '}') {
            pos++
            return result
        }
        while (true) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            if (pos >= text.length || text[pos] != ':') error("Expected ':' at $pos")
            pos++
            result[key] = parseValue()
            skipWhitespace()
            if (pos >= text.length) error("Unterminated object")
            when (text[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return result
                }
                else -> error("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        pos++ // '['
        val result = ArrayList<Any?>()
        skipWhitespace()
        if (pos < text.length && text[pos] == ']') {
            pos++
            return result
        }
        while (true) {
            result.add(parseValue())
            skipWhitespace()
            if (pos >= text.length) error("Unterminated array")
            when (text[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return result
                }
                else -> error("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        if (pos >= text.length || text[pos] != '"') error("Expected '\"' at $pos")
        pos++
        val sb = StringBuilder()
        while (pos < text.length) {
            val ch = text[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) error("Unterminated escape")
                    when (val esc = text[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) error("Invalid unicode escape")
                            val code = text.substring(pos, pos + 4).toInt(16)
                            pos += 4
                            sb.append(code.toChar())
                        }
                        else -> error("Invalid escape '\\$esc'")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (text[pos] == '-') pos++
        while (pos < text.length && text[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < text.length && text[pos] == '.') {
            isFloat = true
            pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
        }
        if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
        }
        val slice = text.substring(start, pos)
        return if (isFloat) slice.toDouble() else (slice.toLongOrNull() ?: slice.toDouble())
    }

    private fun parseLiteral(expected: String, value: Any?): Any? {
        if (!text.startsWith(expected, pos)) error("Expected '$expected' at $pos")
        pos += expected.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < text.length && text[pos] in " \t\r\n") pos++
    }
}
