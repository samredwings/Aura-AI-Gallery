package ai.sakana.aura.gallery.domain.agent

/** Reveals only the first top-level JSON message string during structured response streaming. */
internal class AgentMessageStreamDecoder {
    private val raw = StringBuilder()

    fun append(chunk: String): String? {
        raw.append(chunk)
        return currentMessage()
    }

    fun currentMessage(): String? {
        val json = raw.toString()
        val objectStart = json.indexOf('{')
        if (objectStart < 0) return null
        var index = skipWhitespace(json, objectStart + 1)
        val key = readCompleteString(json, index) ?: return null
        if (key.first != "message") return null
        index = skipWhitespace(json, key.second)
        if (index >= json.length || json[index++] != ':') return null
        index = skipWhitespace(json, index)
        if (index >= json.length || json[index] != '"') return null
        return readPartialString(json, index)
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
                    when (val e = json[i++]) {
                        '"', '\\', '/' -> result.append(e)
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
                    when (val e = json[i++]) {
                        '"', '\\', '/' -> result.append(e)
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

    private fun skipWhitespace(text: String, start: Int): Int {
        var i = start
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }
}
