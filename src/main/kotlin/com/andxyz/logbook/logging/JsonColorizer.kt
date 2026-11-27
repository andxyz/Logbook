package com.andxyz.logbook.logging

import ch.qos.logback.classic.Level

internal object JsonColorizer {
    private const val ESC = "\u001B["
    private const val RESET = "${ESC}0m"
    private const val KEY = "${ESC}36m"
    private const val STRING = "${ESC}32m"
    private const val LITERAL = "${ESC}35m"
    private const val PUNCTUATION = "${ESC}90m"
    private const val MESSAGE = "${ESC}1m"
    private val LEVEL_KEYS = setOf("\"level\"")
    private val MESSAGE_KEYS = setOf("\"message\"")
    private const val LITERAL_TERMINATORS = ",:{}[] \t\r\n"

    fun colorize(json: String, level: Level): String {
        val out = StringBuilder(json.length * 2)
        var lastKey: String? = null
        var i = 0
        while (i < json.length) {
            val c = json[i]
            when {
                c == '"' -> {
                    val end = stringEnd(json, i)
                    val token = json.substring(i, end)
                    val isKey = nextNonWhitespace(json, end) == ':'
                    val color = when {
                        isKey -> KEY
                        lastKey in LEVEL_KEYS -> levelColor(level)
                        lastKey in MESSAGE_KEYS -> MESSAGE
                        else -> STRING
                    }
                    if (isKey) lastKey = token
                    out.append(color).append(token).append(RESET)
                    i = end
                }
                c in "{}[],:" -> {
                    out.append(PUNCTUATION).append(c).append(RESET)
                    i++
                }
                c.isWhitespace() -> {
                    out.append(c)
                    i++
                }
                else -> {
                    var end = i
                    while (end < json.length && json[end] !in LITERAL_TERMINATORS) end++
                    out.append(LITERAL).append(json, i, end).append(RESET)
                    i = end
                }
            }
        }
        return out.toString()
    }

    private fun levelColor(level: Level): String = when (level.toInt()) {
        Level.ERROR_INT -> "${ESC}1;31m"
        Level.WARN_INT -> "${ESC}1;33m"
        Level.INFO_INT -> "${ESC}1;34m"
        else -> "${ESC}2m"
    }

    private fun stringEnd(json: String, start: Int): Int {
        var i = start + 1
        while (i < json.length) {
            when (json[i]) {
                '\\' -> i += 2
                '"' -> return i + 1
                else -> i++
            }
        }
        return json.length
    }

    private fun nextNonWhitespace(json: String, from: Int): Char? {
        var i = from
        while (i < json.length && json[i].isWhitespace()) i++
        return json.getOrNull(i)
    }
}
