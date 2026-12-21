package ai.antigem.data.execution.contract

/**
 * Rejects duplicate JSON object keys before kotlinx.serialization builds a JsonObject.
 * This matters for signed data: a parser that silently keeps the last duplicate key can make
 * different consumers interpret the same input differently.
 */
object JsonDuplicateKeyGuard {
    fun requireNoDuplicateKeys(source: String, maxDepth: Int = 128) {
        Parser(source, maxDepth).parseDocument()
    }

    private class Parser(private val source: String, private val maxDepth: Int) {
        private var index = 0

        fun parseDocument() {
            skipWhitespace()
            parseValue(0)
            skipWhitespace()
            if (index != source.length) fail("trailing_json_content")
        }

        private fun parseValue(depth: Int) {
            skipWhitespace()
            val current = source.getOrNull(index)
            when (current) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true")
                'f' -> parseLiteral("false")
                'n' -> parseLiteral("null")
                else -> if (current == '-' || isDigit(current)) parseNumber() else fail("json_value_expected")
            }
        }

        private fun parseObject(depth: Int) {
            checkDepth(depth)
            expect('{')
            skipWhitespace()
            if (consumeIf('}')) return
            val keys = HashSet<String>()
            while (true) {
                skipWhitespace()
                if (source.getOrNull(index) != '"') fail("json_object_key_expected")
                val key = parseString()
                if (!keys.add(key)) fail("json_duplicate_object_key")
                skipWhitespace()
                expect(':')
                parseValue(depth)
                skipWhitespace()
                if (consumeIf('}')) return
                expect(',')
            }
        }

        private fun parseArray(depth: Int) {
            checkDepth(depth)
            expect('[')
            skipWhitespace()
            if (consumeIf(']')) return
            while (true) {
                parseValue(depth)
                skipWhitespace()
                if (consumeIf(']')) return
                expect(',')
            }
        }

        private fun parseString(): String {
            expect('"')
            val value = StringBuilder()
            while (index < source.length) {
                val char = source[index++]
                when {
                    char == '"' -> return value.toString()
                    char == '\\' -> {
                        if (index >= source.length) fail("json_string_escape_incomplete")
                        when (val escaped = source[index++]) {
                            '"', '\\', '/' -> value.append(escaped)
                            'b' -> value.append('\b')
                            'f' -> value.append('\u000C')
                            'n' -> value.append('\n')
                            'r' -> value.append('\r')
                            't' -> value.append('\t')
                            'u' -> {
                                if (index + 4 > source.length) fail("json_unicode_escape_incomplete")
                                val code = source.substring(index, index + 4).toIntOrNull(16)
                                    ?: fail("json_unicode_escape_invalid")
                                value.append(code.toChar())
                                index += 4
                            }
                            else -> fail("json_string_escape_invalid")
                        }
                    }
                    char.code < 0x20 -> fail("json_string_control_character")
                    else -> value.append(char)
                }
            }
            fail("json_string_unterminated")
        }

        private fun parseNumber() {
            consumeIf('-')
            if (consumeIf('0')) {
                if (isDigit(source.getOrNull(index))) fail("json_number_leading_zero")
            } else {
                if (!isNonZeroDigit(source.getOrNull(index))) fail("json_number_integer_expected")
                while (isDigit(source.getOrNull(index))) index++
            }
            if (consumeIf('.')) {
                if (!isDigit(source.getOrNull(index))) fail("json_number_fraction_expected")
                while (isDigit(source.getOrNull(index))) index++
            }
            if (consumeIf('e') || consumeIf('E')) {
                if (!consumeIf('+')) consumeIf('-')
                if (!isDigit(source.getOrNull(index))) fail("json_number_exponent_expected")
                while (isDigit(source.getOrNull(index))) index++
            }
        }

        private fun parseLiteral(literal: String) {
            if (!source.startsWith(literal, index)) fail("json_literal_invalid")
            index += literal.length
        }

        private fun skipWhitespace() {
            while (source.getOrNull(index)?.let { it == ' ' || it == '\n' || it == '\r' || it == '\t' } == true) index++
        }

        private fun isDigit(char: Char?): Boolean = char != null && char in '0'..'9'

        private fun isNonZeroDigit(char: Char?): Boolean = char != null && char in '1'..'9'

        private fun checkDepth(depth: Int) {
            if (depth > maxDepth) fail("json_nesting_limit_exceeded")
        }

        private fun expect(char: Char) {
            if (!consumeIf(char)) fail("json_expected_$char")
        }

        private fun consumeIf(char: Char): Boolean {
            if (source.getOrNull(index) != char) return false
            index++
            return true
        }

        private fun fail(reason: String): Nothing =
            throw IllegalArgumentException(reason + "_at_" + index)
    }
}