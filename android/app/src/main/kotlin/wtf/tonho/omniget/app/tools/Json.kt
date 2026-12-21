package wtf.tonho.omniget.app.tools

// Small JSON reader and writer for the tool screens. Values are plain Kotlin: null, Boolean, Long, Double, String,
// List<Any?> and Map<String, Any?> (insertion order kept). Pure Kotlin, so the JVM unit tests run it without Android.

object Json {
  fun parse(text: String): Any? = Reader(text).run { val v = value(); ws(); if (i != s.length) fail("trailing text"); v }

  fun write(v: Any?, pretty: Boolean = false): String = StringBuilder().also { out(it, v, if (pretty) 0 else -1) }.toString()

  private fun out(sb: StringBuilder, v: Any?, depth: Int) {
    fun nl(d: Int) { if (depth >= 0) { sb.append('\n'); repeat(d) { sb.append("  ") } } }
    when (v) {
      null -> sb.append("null")
      is Boolean -> sb.append(v)
      is Double -> if (v.isFinite()) sb.append(if (v == Math.floor(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()) else sb.append("null")
      is Float -> out(sb, v.toDouble(), depth)
      is Number -> sb.append(v.toLong())
      is String -> quote(sb, v)
      is Map<*, *> -> {
        if (v.isEmpty()) { sb.append("{}"); return }
        sb.append('{')
        var first = true
        for ((k, x) in v) {
          if (!first) sb.append(',')
          first = false
          nl(depth + 1)
          quote(sb, k.toString())
          sb.append(if (depth >= 0) ": " else ":")
          out(sb, x, if (depth >= 0) depth + 1 else -1)
        }
        nl(depth)
        sb.append('}')
      }
      is Iterable<*> -> {
        val list = v.toList()
        if (list.isEmpty()) { sb.append("[]"); return }
        sb.append('[')
        list.forEachIndexed { i, x ->
          if (i > 0) sb.append(',')
          nl(depth + 1)
          out(sb, x, if (depth >= 0) depth + 1 else -1)
        }
        nl(depth)
        sb.append(']')
      }
      else -> quote(sb, v.toString())
    }
  }

  private fun quote(sb: StringBuilder, s: String) {
    sb.append('"')
    for (c in s) when (c) {
      '"' -> sb.append("\\\"")
      '\\' -> sb.append("\\\\")
      '\n' -> sb.append("\\n")
      '\r' -> sb.append("\\r")
      '\t' -> sb.append("\\t")
      '\b' -> sb.append("\\b")
      '\u000C' -> sb.append("\\f")
      else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
    }
    sb.append('"')
  }

  class Error(msg: String) : IllegalArgumentException(msg)

  private class Reader(val s: String) {
    var i = 0
    fun fail(what: String): Nothing = throw Error("$what at $i")
    fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    fun value(): Any? {
      ws()
      if (i >= s.length) fail("unexpected end")
      return when (val c = s[i]) {
        '{' -> obj()
        '[' -> arr()
        '"' -> str()
        't' -> word("true", true)
        'f' -> word("false", false)
        'n' -> word("null", null)
        else -> if (c == '-' || c.isDigit()) num() else fail("unexpected '$c'")
      }
    }
    fun word(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) fail("bad literal"); i += w.length; return v }
    fun num(): Any {
      val start = i
      if (s[i] == '-') i++
      while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
      val t = s.substring(start, i)
      return if (t.any { it in ".eE" }) t.toDoubleOrNull() ?: fail("bad number") else t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail("bad number")
    }
    fun str(): String {
      i++
      val sb = StringBuilder()
      while (true) {
        if (i >= s.length) fail("unterminated string")
        val c = s[i++]
        when (c) {
          '"' -> return sb.toString()
          '\\' -> {
            if (i >= s.length) fail("bad escape")
            when (val e = s[i++]) {
              'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
              'u' -> { if (i + 4 > s.length) fail("bad escape"); sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("bad escape")); i += 4 }
              else -> sb.append(e)
            }
          }
          else -> sb.append(c)
        }
      }
    }
    fun arr(): List<Any?> {
      i++
      val out = ArrayList<Any?>()
      ws()
      if (i < s.length && s[i] == ']') { i++; return out }
      while (true) {
        out.add(value())
        ws()
        if (i >= s.length) fail("unterminated array")
        when (s[i++]) { ',' -> continue; ']' -> return out; else -> fail("expected , or ]") }
      }
    }
    fun obj(): Map<String, Any?> {
      i++
      val out = LinkedHashMap<String, Any?>()
      ws()
      if (i < s.length && s[i] == '}') { i++; return out }
      while (true) {
        ws()
        if (i >= s.length || s[i] != '"') fail("expected key")
        val k = str()
        ws()
        if (i >= s.length || s[i++] != ':') fail("expected :")
        out[k] = value()
        ws()
        if (i >= s.length) fail("unterminated object")
        when (s[i++]) { ',' -> continue; '}' -> return out; else -> fail("expected , or }") }
      }
    }
  }
}

/** The envelope every tool call returns: {"ok":true,"data":…} or {"ok":false,"error":{"code","message"}} */
sealed interface ToolResult {
  data class Ok(val data: Any?) : ToolResult
  data class Failed(val code: String, val message: String) : ToolResult

  companion object {
    fun parse(text: String): ToolResult = try {
      val m = Json.parse(text) as? Map<*, *> ?: return Failed("bad_reply", text.take(200))
      if (m["ok"] == true) Ok(m["data"])
      else {
        val e = m["error"] as? Map<*, *>
        Failed(e?.get("code")?.toString() ?: "failed", e?.get("message")?.toString() ?: "")
      }
    } catch (e: Json.Error) {
      Failed("bad_reply", e.message ?: "")
    }
  }
}
