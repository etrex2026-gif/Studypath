package com.example.util

/**
 * Strict, dependency-free UTF-8 JSON AST, parser, and serializer.
 * Rejects comments, trailing commas, single quotes, and malformed tokens
 * with line and column diagnostics.
 */
sealed class JsonValue {
    data class Obj(val entries: LinkedHashMap<String, JsonValue>) : JsonValue() {
        operator fun get(key: String): JsonValue? = entries[key]
        fun stringOrNull(key: String): String? = (entries[key] as? Str)?.value
        fun intOrNull(key: String): Int? = (entries[key] as? Num)?.toIntOrNull()
        fun longOrNull(key: String): Long? = (entries[key] as? Num)?.toLongOrNull()
        fun doubleOrNull(key: String): Double? = (entries[key] as? Num)?.toDoubleOrNull()
        fun boolOrNull(key: String): Boolean? = (entries[key] as? Bool)?.value
        fun objOrNull(key: String): Obj? = entries[key] as? Obj
        fun arrOrNull(key: String): Arr? = entries[key] as? Arr
        fun isNull(key: String): Boolean = entries[key] is Null
        fun hasKey(key: String): Boolean = entries.containsKey(key)
    }

    data class Arr(val items: List<JsonValue>) : JsonValue()
    data class Str(val value: String) : JsonValue()
    data class Num(val raw: String) : JsonValue() {
        fun toIntOrNull(): Int? {
            if (raw.contains('.') || raw.contains('e') || raw.contains('E')) {
                val d = raw.toDoubleOrNull() ?: return null
                return if (d % 1.0 == 0.0 && d >= Int.MIN_VALUE && d <= Int.MAX_VALUE) d.toInt() else null
            }
            return raw.toIntOrNull()
        }

        fun toLongOrNull(): Long? {
            if (raw.contains('.') || raw.contains('e') || raw.contains('E')) return null
            return raw.toLongOrNull()
        }

        fun toDoubleOrNull(): Double? = raw.toDoubleOrNull()
    }

    data class Bool(val value: Boolean) : JsonValue()
    data object Null : JsonValue()
}

class JsonSyntaxException(message: String) : IllegalArgumentException(message)

object StudyJson {
    fun parse(input: String): JsonValue {
        val clean = if (input.startsWith("\uFEFF")) input.substring(1) else input
        val parser = Parser(clean)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            throw JsonSyntaxException("Unexpected trailing content at ${parser.positionString()}")
        }
        return value
    }

    fun parseObject(input: String): JsonValue.Obj {
        val v = parse(input)
        return v as? JsonValue.Obj
            ?: throw JsonSyntaxException("Expected root JSON object { ... }")
    }

    fun stringify(value: JsonValue, pretty: Boolean = true): String {
        val sb = StringBuilder(256)
        writeValue(sb, value, pretty, 0)
        return sb.toString()
    }

    fun objOf(vararg pairs: Pair<String, JsonValue?>): JsonValue.Obj {
        val map = LinkedHashMap<String, JsonValue>()
        for ((k, v) in pairs) {
            map[k] = v ?: JsonValue.Null
        }
        return JsonValue.Obj(map)
    }

    fun str(value: String?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Str(value)
    fun num(value: Int?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Num(value.toString())
    fun num(value: Long?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Num(value.toString())
    fun num(value: Double?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Num(value.toString())
    fun bool(value: Boolean?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Bool(value)
    fun arr(items: List<JsonValue>): JsonValue.Arr = JsonValue.Arr(items)

    private fun writeValue(sb: StringBuilder, value: JsonValue, pretty: Boolean, indent: Int) {
        when (value) {
            is JsonValue.Null -> sb.append("null")
            is JsonValue.Bool -> sb.append(if (value.value) "true" else "false")
            is JsonValue.Num -> sb.append(value.raw)
            is JsonValue.Str -> writeEscapedString(sb, value.value)
            is JsonValue.Arr -> {
                if (value.items.isEmpty()) {
                    sb.append("[]")
                } else {
                    sb.append('[')
                    if (pretty) sb.append('\n')
                    value.items.forEachIndexed { idx, item ->
                        if (pretty) repeat(indent + 2) { sb.append(' ') }
                        writeValue(sb, item, pretty, indent + 2)
                        if (idx < value.items.lastIndex) sb.append(',')
                        if (pretty) sb.append('\n')
                    }
                    if (pretty) repeat(indent) { sb.append(' ') }
                    sb.append(']')
                }
            }
            is JsonValue.Obj -> {
                if (value.entries.isEmpty()) {
                    sb.append("{}")
                } else {
                    sb.append('{')
                    if (pretty) sb.append('\n')
                    var idx = 0
                    val size = value.entries.size
                    for ((k, v) in value.entries) {
                        if (pretty) repeat(indent + 2) { sb.append(' ') }
                        writeEscapedString(sb, k)
                        sb.append(if (pretty) ": " else ":")
                        writeValue(sb, v, pretty, indent + 2)
                        if (idx < size - 1) sb.append(',')
                        if (pretty) sb.append('\n')
                        idx++
                    }
                    if (pretty) repeat(indent) { sb.append(' ') }
                    sb.append('}')
                }
            }
        }
    }

    private fun writeEscapedString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch) // Preserves UTF-8 Ethiopic/Amharic characters directly
                    }
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        private var pos = 0
        private var line = 1
        private var col = 1

        fun isAtEnd(): Boolean = pos >= src.length

        fun positionString(): String = "line $line, column $col"

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r' -> advance()
                    '\n' -> {
                        pos++
                        line++
                        col = 1
                    }
                    else -> return
                }
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            if (isAtEnd()) throw JsonSyntaxException("Unexpected end of JSON at ${positionString()}")
            return when (val c = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw JsonSyntaxException("Unexpected character '$c' at ${positionString()}")
            }
        }

        private fun parseObject(): JsonValue.Obj {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, JsonValue>()
            if (!isAtEnd() && src[pos] == '}') {
                advance()
                return JsonValue.Obj(map)
            }
            while (true) {
                skipWhitespace()
                if (isAtEnd() || src[pos] != '"') {
                    throw JsonSyntaxException("Expected string property key at ${positionString()}")
                }
                val key = parseString()
                skipWhitespace()
                if (isAtEnd() || src[pos] != ':') {
                    throw JsonSyntaxException("Expected ':' after key '$key' at ${positionString()}")
                }
                advance()
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (isAtEnd()) throw JsonSyntaxException("Unterminated object at ${positionString()}")
                when (src[pos]) {
                    ',' -> {
                        advance()
                        skipWhitespace()
                        if (!isAtEnd() && src[pos] == '}') {
                            throw JsonSyntaxException("Trailing comma is not allowed in object at ${positionString()}")
                        }
                    }
                    '}' -> {
                        advance()
                        return JsonValue.Obj(map)
                    }
                    else -> throw JsonSyntaxException("Expected ',' or '}' at ${positionString()}")
                }
            }
        }

        private fun parseArray(): JsonValue.Arr {
            expect('[')
            skipWhitespace()
            val list = mutableListOf<JsonValue>()
            if (!isAtEnd() && src[pos] == ']') {
                advance()
                return JsonValue.Arr(list)
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (isAtEnd()) throw JsonSyntaxException("Unterminated array at ${positionString()}")
                when (src[pos]) {
                    ',' -> {
                        advance()
                        skipWhitespace()
                        if (!isAtEnd() && src[pos] == ']') {
                            throw JsonSyntaxException("Trailing comma is not allowed in array at ${positionString()}")
                        }
                    }
                    ']' -> {
                        advance()
                        return JsonValue.Arr(list)
                    }
                    else -> throw JsonSyntaxException("Expected ',' or ']' at ${positionString()}")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos]
                when {
                    c == '"' -> {
                        advance()
                        return sb.toString()
                    }
                    c == '\\' -> {
                        advance()
                        if (isAtEnd()) throw JsonSyntaxException("Unterminated escape sequence at ${positionString()}")
                        when (val esc = src[pos]) {
                            '"' -> { sb.append('"'); advance() }
                            '\\' -> { sb.append('\\'); advance() }
                            '/' -> { sb.append('/'); advance() }
                            'b' -> { sb.append('\b'); advance() }
                            'f' -> { sb.append('\u000C'); advance() }
                            'n' -> { sb.append('\n'); advance() }
                            'r' -> { sb.append('\r'); advance() }
                            't' -> { sb.append('\t'); advance() }
                            'u' -> {
                                advance()
                                if (pos + 4 > src.length) {
                                    throw JsonSyntaxException("Invalid \\u escape at ${positionString()}")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw JsonSyntaxException("Invalid hex '\\u$hex' at ${positionString()}")
                                sb.append(code.toChar())
                                repeat(4) { advance() }
                            }
                            else -> throw JsonSyntaxException("Invalid escape '\\$esc' at ${positionString()}")
                        }
                    }
                    c.code < 0x20 -> throw JsonSyntaxException("Unescaped control character in string at ${positionString()}")
                    else -> {
                        sb.append(c)
                        advance()
                    }
                }
            }
            throw JsonSyntaxException("Unterminated string literal at ${positionString()}")
        }

        private fun parseBoolean(): JsonValue.Bool {
            return if (src.startsWith("true", pos)) {
                repeat(4) { advance() }
                JsonValue.Bool(true)
            } else if (src.startsWith("false", pos)) {
                repeat(5) { advance() }
                JsonValue.Bool(false)
            } else {
                throw JsonSyntaxException("Invalid boolean literal at ${positionString()}")
            }
        }

        private fun parseNull(): JsonValue.Null {
            if (src.startsWith("null", pos)) {
                repeat(4) { advance() }
                return JsonValue.Null
            }
            throw JsonSyntaxException("Invalid literal at ${positionString()}")
        }

        private fun parseNumber(): JsonValue.Num {
            val start = pos
            if (src[pos] == '-') advance()
            if (isAtEnd() || src[pos] !in '0'..'9') {
                throw JsonSyntaxException("Invalid number at ${positionString()}")
            }
            if (src[pos] == '0') {
                advance()
                if (!isAtEnd() && src[pos] in '0'..'9') {
                    throw JsonSyntaxException("Leading zeros are not allowed in JSON numbers at ${positionString()}")
                }
            } else {
                while (!isAtEnd() && src[pos] in '0'..'9') advance()
            }
            if (!isAtEnd() && src[pos] == '.') {
                advance()
                if (isAtEnd() || src[pos] !in '0'..'9') {
                    throw JsonSyntaxException("Expected digit after decimal point at ${positionString()}")
                }
                while (!isAtEnd() && src[pos] in '0'..'9') advance()
            }
            if (!isAtEnd() && (src[pos] == 'e' || src[pos] == 'E')) {
                advance()
                if (!isAtEnd() && (src[pos] == '+' || src[pos] == '-')) advance()
                if (isAtEnd() || src[pos] !in '0'..'9') {
                    throw JsonSyntaxException("Expected exponent digits at ${positionString()}")
                }
                while (!isAtEnd() && src[pos] in '0'..'9') advance()
            }
            return JsonValue.Num(src.substring(start, pos))
        }

        private fun expect(expected: Char) {
            if (isAtEnd() || src[pos] != expected) {
                throw JsonSyntaxException("Expected '$expected' at ${positionString()}")
            }
            advance()
        }

        private fun advance() {
            if (src[pos] == '\n') {
                line++
                col = 1
            } else {
                col++
            }
            pos++
        }
    }
}
