package app.starlingmap.engine

import java.math.BigDecimal

// JSON the way the page writes it. Android's org.json escapes every slash and
// loses the order of the fields, and a message has 512 bytes to live in.
// Objects are Map<String, Any?>, arrays List<Any?>, numbers Long or Double.
object Json {
    class Bad(message: String) : Exception(message)

    fun write(value: Any?): String = StringBuilder().also { put(it, value) }.toString()

    fun read(text: String): Any? = Reader(text).document()

    @Suppress("UNCHECKED_CAST")
    fun readObject(text: String): Map<String, Any?>? =
        try {
            read(text) as? Map<String, Any?>
        } catch (e: Bad) {
            null
        }

    // Number.isSafeInteger: 5 and 5.0 are the same number on the wire.
    fun safeInt(v: Any?): Long? {
        val n = when (v) {
            is Int -> v.toLong()
            is Long -> v
            is Double -> if (v.isFinite() && v == Math.rint(v) && Math.abs(v) <= MAX_SAFE) v.toLong() else return null
            else -> return null
        }
        return if (n in -MAX_SAFE_LONG..MAX_SAFE_LONG) n else null
    }

    fun number(v: Any?): Double? = (v as? Number)?.toDouble()?.takeIf { it.isFinite() }

    private const val MAX_SAFE_LONG = 9007199254740991L
    private const val MAX_SAFE = 9007199254740991.0

    private fun put(out: StringBuilder, v: Any?) {
        when (v) {
            null -> out.append("null")
            is String -> quote(out, v)
            is Boolean -> out.append(v)
            is Int, is Long -> out.append(v)
            is Number -> out.append(num(v.toDouble()))
            is Map<*, *> -> {
                out.append('{')
                var first = true
                for ((k, x) in v) {
                    if (!first) out.append(',')
                    first = false
                    quote(out, k as String)
                    out.append(':')
                    put(out, x)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                v.forEachIndexed { i, x ->
                    if (i > 0) out.append(',')
                    put(out, x)
                }
                out.append(']')
            }
            else -> throw IllegalArgumentException("not JSON: ${v.javaClass}")
        }
    }

    private fun num(d: Double): String {
        if (!d.isFinite()) return "null"
        if (d == 0.0) return "0"
        val plain = BigDecimal(d.toString()).stripTrailingZeros()
        val size = Math.abs(d)
        if (size >= 1e-6 && size < 1e21) return plain.toPlainString()
        // 1.5e-7, 1e+21: the page's own form for the very small and the very large.
        val digits = plain.unscaledValue().abs().toString()
        val exp = digits.length - 1 - plain.scale()
        val body = if (digits.length == 1) digits else "${digits[0]}.${digits.substring(1)}"
        return (if (d < 0) "-" else "") + body + "e" + (if (exp < 0) "-" else "+") + Math.abs(exp)
    }

    private fun quote(out: StringBuilder, s: String) {
        out.append('"')
        for (i in s.indices) {
            val c = s[i]
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\b' -> out.append("\\b")
                c == '\u000c' -> out.append("\\f")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' || loneSurrogate(s, i) -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> out.append(c)
            }
        }
        out.append('"')
    }

    internal fun loneSurrogate(s: String, i: Int): Boolean {
        val c = s[i]
        if (c.isHighSurrogate()) return !(i + 1 < s.length && s[i + 1].isLowSurrogate())
        if (c.isLowSurrogate()) return !(i > 0 && s[i - 1].isHighSurrogate())
        return false
    }

    private class Reader(private val s: String) {
        private var i = 0

        fun document(): Any? {
            val v = value(0)
            space()
            if (i != s.length) bad()
            return v
        }

        private fun bad(): Nothing = throw Bad("bad JSON at $i")

        private fun space() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
        }

        private fun value(depth: Int): Any? {
            // Everything read here came off the wire or the disk; nothing honest is nested this deep.
            if (depth > 64) bad()
            space()
            if (i >= s.length) bad()
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> num()
            }
        }

        private fun word(w: String, v: Any?): Any? {
            if (!s.startsWith(w, i)) bad()
            i += w.length
            return v
        }

        private fun obj(depth: Int): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++
            space()
            if (i < s.length && s[i] == '}') return out.also { i++ }
            while (true) {
                space()
                if (i >= s.length || s[i] != '"') bad()
                val k = str()
                space()
                if (i >= s.length || s[i] != ':') bad()
                i++
                out[k] = value(depth + 1)
                space()
                if (i >= s.length) bad()
                when (s[i++]) {
                    ',' -> Unit
                    '}' -> return out
                    else -> bad()
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            val out = ArrayList<Any?>()
            i++
            space()
            if (i < s.length && s[i] == ']') return out.also { i++ }
            while (true) {
                out += value(depth + 1)
                space()
                if (i >= s.length) bad()
                when (s[i++]) {
                    ',' -> Unit
                    ']' -> return out
                    else -> bad()
                }
            }
        }

        private fun str(): String {
            val out = StringBuilder()
            i++
            while (true) {
                if (i >= s.length) bad()
                val c = s[i++]
                when {
                    c == '"' -> return out.toString()
                    c < ' ' -> bad()
                    c != '\\' -> out.append(c)
                    else -> {
                        if (i >= s.length) bad()
                        when (s[i++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000c')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > s.length || !HEX4.matches(s.substring(i, i + 4))) bad()
                                out.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> bad()
                        }
                    }
                }
            }
        }

        private fun num(): Any {
            val m = NUM.find(s, i)?.takeIf { it.range.first == i } ?: bad()
            i = m.range.last + 1
            val t = m.value
            if (t != "-0" && t.none { it == '.' || it == 'e' || it == 'E' }) t.toLongOrNull()?.let { return it }
            return t.toDouble()
        }
    }

    private val NUM = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
    private val HEX4 = Regex("[0-9a-fA-F]{4}")
}
