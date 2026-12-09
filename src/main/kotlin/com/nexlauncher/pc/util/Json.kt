package com.nexlauncher.pc.util

/**
 * A small, strict JSON reader/writer.
 *
 * The launcher parses Mojang version manifests, version metadata, asset indexes,
 * Modrinth responses and its own instance files. A 250-line parser is cheaper than
 * shipping a serialization runtime with the launcher, and it keeps the Windows
 * download small (one of the goals for this build).
 */
sealed interface Json {
    object Null : Json
    data class Bool(val value: Boolean) : Json
    data class Num(val value: Double) : Json
    data class Str(val value: String) : Json
    data class Arr(val items: List<Json>) : Json
    data class Obj(val fields: Map<String, Json>) : Json

    operator fun get(key: String): Json? = (this as? Obj)?.fields?.get(key)
    operator fun get(index: Int): Json? = (this as? Arr)?.items?.getOrNull(index)

    fun stringOrNull(key: String): String? = (this[key] as? Str)?.value ?: (this[key] as? Num)?.let { formatNumber(it.value) }
    fun string(key: String, fallback: String = ""): String = stringOrNull(key) ?: fallback
    fun intOrNull(key: String): Int? = (this[key] as? Num)?.value?.toInt()
    fun int(key: String, fallback: Int = 0): Int = intOrNull(key) ?: fallback
    fun long(key: String, fallback: Long = 0L): Long = (this[key] as? Num)?.value?.toLong() ?: fallback
    fun boolOrNull(key: String): Boolean? = (this[key] as? Bool)?.value
    fun bool(key: String, fallback: Boolean = false): Boolean = boolOrNull(key) ?: fallback
    fun array(key: String): List<Json> = (this[key] as? Arr)?.items.orEmpty()
    fun obj(key: String): Json? = this[key] as? Obj
    fun stringList(key: String): List<String> = array(key).mapNotNull { (it as? Str)?.value }
    fun strings(): List<String> = (this as? Arr)?.items.orEmpty().mapNotNull { (it as? Str)?.value }

    /** The items when this value is an array, otherwise empty. */
    fun items(): List<Json> = (this as? Arr)?.items.orEmpty()

    fun encode(): String = buildString { writeTo(this) }
}

private fun formatNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

private fun Json.writeTo(out: StringBuilder) {
    when (this) {
        Json.Null -> out.append("null")
        is Json.Bool -> out.append(value)
        is Json.Num -> out.append(formatNumber(value))
        is Json.Str -> out.append(quote(value))
        is Json.Arr -> {
            out.append('[')
            items.forEachIndexed { index, item ->
                if (index > 0) out.append(',')
                item.writeTo(out)
            }
            out.append(']')
        }
        is Json.Obj -> {
            out.append('{')
            var first = true
            for ((key, value) in fields) {
                if (!first) out.append(',')
                first = false
                out.append(quote(key)).append(':')
                value.writeTo(out)
            }
            out.append('}')
        }
    }
}

private fun quote(text: String): String {
    val out = StringBuilder(text.length + 2)
    out.append('"')
    for (ch in text) {
        when (ch) {
            '"' -> out.append("\\\"")
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            '\b' -> out.append("\\b")
            '\u000C' -> out.append("\\f")
            else -> if (ch < ' ') out.append(String.format("\\u%04x", ch.code)) else out.append(ch)
        }
    }
    out.append('"')
    return out.toString()
}

fun obj(vararg pairs: Pair<String, Json?>): Json {
    val map = LinkedHashMap<String, Json>()
    for ((key, value) in pairs) map[key] = value ?: Json.Null
    return Json.Obj(map)
}

fun arr(items: List<Json>): Json = Json.Arr(items)
fun arr(vararg items: Json): Json = Json.Arr(items.toList())
fun str(value: String?): Json = if (value == null) Json.Null else Json.Str(value)
fun num(value: Number): Json = Json.Num(value.toDouble())
fun bool(value: Boolean): Json = if (value) Json.Bool(true) else Json.Bool(false)

fun parseJson(text: String): Json {
    val reader = JsonReader(text)
    val value = reader.readValue()
    reader.skipWhitespace()
    if (!reader.atEnd()) throw JsonException("Trailing data at offset ${reader.position}")
    return value
}

class JsonException(message: String) : Exception(message)

private class JsonReader(private val text: String) {
    var position = 0
        private set

    fun atEnd(): Boolean = position >= text.length
    fun skipWhitespace() {
        while (position < text.length && text[position].isWhitespace()) position++
    }

    fun readValue(): Json {
        skipWhitespace()
        if (atEnd()) throw JsonException("Unexpected end of input")
        return when (val ch = text[position]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> Json.Str(readString())
            't' -> readLiteral("true", Json.Bool(true))
            'f' -> readLiteral("false", Json.Bool(false))
            'n' -> readLiteral("null", Json.Null)
            else -> if (ch == '-' || ch.isDigit()) readNumber() else throw JsonException("Unexpected '$ch' at $position")
        }
    }

    private fun readLiteral(literal: String, value: Json): Json {
        if (!text.startsWith(literal, position)) throw JsonException("Expected $literal at $position")
        position += literal.length
        return value
    }

    private fun readNumber(): Json {
        val start = position
        if (position < text.length && text[position] == '-') position++
        while (position < text.length && (text[position].isDigit() || text[position] in ".eE+-")) position++
        val slice = text.substring(start, position)
        val parsed = slice.toDoubleOrNull() ?: throw JsonException("Bad number '$slice' at $start")
        return Json.Num(parsed)
    }

    private fun readString(): String {
        if (text[position] != '"') throw JsonException("Expected string at $position")
        position++
        val out = StringBuilder()
        while (true) {
            if (atEnd()) throw JsonException("Unterminated string")
            when (val ch = text[position++]) {
                '"' -> return out.toString()
                '\\' -> {
                    if (atEnd()) throw JsonException("Unterminated escape")
                    when (val esc = text[position++]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (position + 4 > text.length) throw JsonException("Bad unicode escape")
                            val hex = text.substring(position, position + 4)
                            position += 4
                            out.append(hex.toInt(16).toChar())
                        }
                        else -> throw JsonException("Bad escape '\\$esc'")
                    }
                }
                else -> out.append(ch)
            }
        }
    }

    private fun readObject(): Json {
        position++ // {
        val fields = LinkedHashMap<String, Json>()
        skipWhitespace()
        if (!atEnd() && text[position] == '}') {
            position++
            return Json.Obj(fields)
        }
        while (true) {
            skipWhitespace()
            val key = readString()
            skipWhitespace()
            if (atEnd() || text[position] != ':') throw JsonException("Expected ':' at $position")
            position++
            fields[key] = readValue()
            skipWhitespace()
            if (atEnd()) throw JsonException("Unterminated object")
            when (text[position++]) {
                ',' -> continue
                '}' -> return Json.Obj(fields)
                else -> throw JsonException("Expected ',' or '}' at ${position - 1}")
            }
        }
    }

    private fun readArray(): Json {
        position++ // [
        val items = ArrayList<Json>()
        skipWhitespace()
        if (!atEnd() && text[position] == ']') {
            position++
            return Json.Arr(items)
        }
        while (true) {
            items.add(readValue())
            skipWhitespace()
            if (atEnd()) throw JsonException("Unterminated array")
            when (text[position++]) {
                ',' -> continue
                ']' -> return Json.Arr(items)
                else -> throw JsonException("Expected ',' or ']' at ${position - 1}")
            }
        }
    }
}
