package ai.sakana.aura.gallery.domain.agent

/** Reveals only the top-level JSON message string during structured response streaming. */
internal class AgentMessageStreamDecoder {
    private val raw = StringBuilder()
    private var messageValueStart: Int? = null

    var isTruncated: Boolean = false
        private set

    fun append(chunk: String): String? {
        val limit = messageValueStart?.let { it + MAX_MESSAGE_BUFFER_CHARS + 2 } ?: MAX_UNPARSED_BUFFER_CHARS
        if (raw.length < limit) raw.append(chunk, 0, minOf(chunk.length, limit - raw.length))
        return currentMessage()
    }

    fun currentMessage(): String? {
        val json = raw.toString()
        val valueStart = messageValueStart ?: findTopLevelMessageValue(json)?.also { start ->
            messageValueStart = start
            val limit = start + MAX_MESSAGE_BUFFER_CHARS + 2
            if (raw.length > limit) raw.setLength(limit)
        } ?: run {
            if (raw.length >= MAX_UNPARSED_BUFFER_CHARS) isTruncated = true
            return null
        }
        if (valueStart >= raw.length || raw[valueStart] != '"') return null
        val limit = valueStart + MAX_MESSAGE_BUFFER_CHARS + 2
        if (raw.length >= limit && !hasClosingQuote(raw, valueStart, limit)) {
            isTruncated = true
        }
        return readPartialString(raw.toString(), valueStart).take(MAX_MESSAGE_BUFFER_CHARS)
    }

    /** Walks top-level properties and skips complete non-message JSON values safely. */
    private fun findTopLevelMessageValue(json: String): Int? {
        val objectStart = json.indexOf('{')
        if (objectStart < 0) return null
        var index = skipWhitespace(json, objectStart + 1)
        while (index < json.length && json[index] != '}') {
            val key = readCompleteString(json, index) ?: return null
            index = skipWhitespace(json, key.second)
            if (index >= json.length || json[index] != ':') return null
            index = skipWhitespace(json, index + 1)
            if (key.first == "message") return index.takeIf { it < json.length && json[it] == '"' }
            index = skipJsonValue(json, index) ?: return null
            index = skipWhitespace(json, index)
            if (index < json.length && json[index] == ',') {
                index = skipWhitespace(json, index + 1)
            } else if (index >= json.length || json[index] != '}') {
                return null
            }
        }
        return null
    }

    /** Returns the first character after one complete JSON value, or null while it is partial. */
    private fun skipJsonValue(json: String, start: Int): Int? {
        if (start >= json.length) return null
        if (json[start] == '"') return readCompleteString(json, start)?.second

        val opening = json[start]
        if (opening == '{' || opening == '[') {
            val stack = ArrayDeque<Char>()
            stack.addLast(if (opening == '{') '}' else ']')
            var index = start + 1
            var inString = false
            var escaped = false
            while (index < json.length) {
                val char = json[index++]
                if (inString) {
                    when {
                        escaped -> escaped = false
                        char == '\\' -> escaped = true
                        char == '"' -> inString = false
                    }
                } else {
                    when (char) {
                        '"' -> inString = true
                        '{' -> stack.addLast('}')
                        '[' -> stack.addLast(']')
                        '}', ']' -> {
                            if (stack.removeLastOrNull() != char) return null
                            if (stack.isEmpty()) return index
                        }
                    }
                }
            }
            return null
        }

        var index = start
        while (index < json.length && json[index] != ',' && json[index] != '}') index++
        return index.takeIf { it > start }
    }

    private fun readCompleteString(json: String, start: Int): Pair<String, Int>? {
        if (start >= json.length || json[start] != '"') return null
        val result = StringBuilder()
        var i = start + 1
        while (i < json.length) {
            val c = json[i++]
            when {
                c == '"' -> return result.toString() to i
                c == '\\' -> {
                    if (i >= json.length) return null
                    when (val escaped = json[i++]) {
                        '"', '\\', '/' -> result.append(escaped)
                        'b' -> result.append(8.toChar())
                        'f' -> result.append(12.toChar())
                        'n' -> result.append(10.toChar())
                        'r' -> result.append(13.toChar())
                        't' -> result.append(9.toChar())
                        'u' -> {
                            if (i + 4 > json.length) return null
                            val code = json.substring(i, i + 4).toIntOrNull(16) ?: return null
                            result.append(code.toChar())
                            i += 4
                        }
                        else -> return null
                    }
                }
                c.code < 0x20 -> return null
                else -> result.append(c)
            }
        }
        return null
    }

    private fun readPartialString(json: String, start: Int): String {
        val result = StringBuilder()
        var i = start + 1
        while (i < json.length) {
            val c = json[i++]
            when {
                c == '"' -> return result.toString()
                c == '\\' -> {
                    if (i >= json.length) break
                    when (val escaped = json[i++]) {
                        '"', '\\', '/' -> result.append(escaped)
                        'b' -> result.append(8.toChar())
                        'f' -> result.append(12.toChar())
                        'n' -> result.append(10.toChar())
                        'r' -> result.append(13.toChar())
                        't' -> result.append(9.toChar())
                        'u' -> {
                            if (i + 4 > json.length) break
                            val code = json.substring(i, i + 4).toIntOrNull(16) ?: break
                            result.append(code.toChar())
                            i += 4
                        }
                        else -> break
                    }
                }
                c.code < 0x20 -> break
                else -> result.append(c)
            }
        }
        return result.toString()
    }

    private fun hasClosingQuote(text: CharSequence, start: Int, limit: Int): Boolean {
        var escaped = false
        var index = start + 1
        val end = minOf(text.length, limit)
        while (index < end) {
            val char = text[index++]
            if (escaped) {
                escaped = false
            } else {
                when (char) {
                    '\\' -> escaped = true
                    '"' -> return true
                }
            }
        }
        return false
    }

    private fun skipWhitespace(text: String, start: Int): Int {
        var i = start
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }

    private companion object {
        const val MAX_MESSAGE_BUFFER_CHARS = 16 * 1024
        const val MAX_UNPARSED_BUFFER_CHARS = 64 * 1024
    }
}
