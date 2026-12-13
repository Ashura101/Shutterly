package com.shutterly.media

/**
 * Minimal pure-Kotlin RFC-8259 JSON reader/writer shared by the DataStore-backed stores.
 *
 * Deliberately dependency-free so JVM unit tests can exercise persistence codecs without
 * Android stubs. Supports the subset the stores emit: objects, arrays, strings, booleans, null,
 * and integral/floating point numbers. Malformed input throws; callers decide how to degrade.
 */
internal object MiniJson {

  fun parse(raw: String): Any? = Reader(raw).readValue()

  fun appendString(sb: StringBuilder, text: String) {
    sb.append('"')
    for (ch in text) {
      when (ch) {
        '"' -> sb.append("\\\"")
        '\\' -> sb.append("\\\\")
        '\b' -> sb.append("\\b")
        '\u000C' -> sb.append("\\f")
        '\n' -> sb.append("\\n")
        '\r' -> sb.append("\\r")
        '\t' -> sb.append("\\t")
        else ->
            if (ch.code < 0x20) {
              sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
            } else {
              sb.append(ch)
            }
      }
    }
    sb.append('"')
  }

  private class Reader(private val input: String) {
    private var pos = 0

    fun readValue(): Any? {
      skipWhitespace()
      if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
      return when (val ch = input[pos]) {
        '{' -> readObject()
        '[' -> readArray()
        '"' -> readString()
        't' -> expectLiteral("true", true)
        'f' -> expectLiteral("false", false)
        'n' -> expectLiteral("null", null)
        '-', in '0'..'9' -> readNumber()
        else -> throw IllegalArgumentException("Unexpected JSON char '$ch' at $pos")
      }
    }

    private fun readObject(): Map<String, Any?> {
      pos += 1 // '{'
      val map = LinkedHashMap<String, Any?>()
      skipWhitespace()
      if (peek() == '}') {
        pos += 1
        return map
      }
      while (true) {
        skipWhitespace()
        val key = readString()
        skipWhitespace()
        expectChar(':')
        val value = readValue()
        map[key] = value
        skipWhitespace()
        when (peek()) {
          ',' -> pos += 1
          '}' -> {
            pos += 1
            return map
          }
          else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
        }
      }
    }

    private fun readArray(): List<Any?> {
      pos += 1 // '['
      val list = ArrayList<Any?>()
      skipWhitespace()
      if (peek() == ']') {
        pos += 1
        return list
      }
      while (true) {
        list.add(readValue())
        skipWhitespace()
        when (peek()) {
          ',' -> pos += 1
          ']' -> {
            pos += 1
            return list
          }
          else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
        }
      }
    }

    private fun readString(): String {
      expectChar('"')
      val sb = StringBuilder()
      while (pos < input.length) {
        val ch = input[pos++]
        when (ch) {
          '"' -> return sb.toString()
          '\\' -> {
            if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
            val esc = input[pos++]
            when (esc) {
              '"', '\\', '/' -> sb.append(esc)
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'u' -> {
                if (pos + 4 > input.length) throw IllegalArgumentException("Invalid unicode escape")
                val hex = input.substring(pos, pos + 4)
                sb.append(hex.toInt(16).toChar())
                pos += 4
              }
              else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
            }
          }
          else -> sb.append(ch)
        }
      }
      throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun readNumber(): Number {
      val start = pos
      if (peek() == '-') pos += 1
      while (pos < input.length && input[pos] in '0'..'9') pos += 1
      var isFloat = false
      if (pos < input.length && input[pos] == '.') {
        isFloat = true
        pos += 1
        while (pos < input.length && input[pos] in '0'..'9') pos += 1
      }
      if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
        isFloat = true
        pos += 1
        if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos += 1
        while (pos < input.length && input[pos] in '0'..'9') pos += 1
      }
      val raw = input.substring(start, pos)
      return if (isFloat) raw.toDouble() else raw.toLong()
    }

    private fun expectLiteral(literal: String, value: Any?): Any? {
      if (!input.startsWith(literal, pos)) {
        throw IllegalArgumentException("Expected '$literal' at $pos")
      }
      pos += literal.length
      return value
    }

    private fun expectChar(expected: Char) {
      skipWhitespace()
      if (pos >= input.length || input[pos] != expected) {
        throw IllegalArgumentException("Expected '$expected' at $pos")
      }
      pos += 1
    }

    private fun peek(): Char = if (pos < input.length) input[pos] else '\u0000'

    private fun skipWhitespace() {
      while (pos < input.length && input[pos].isWhitespace()) pos += 1
    }
  }
}
