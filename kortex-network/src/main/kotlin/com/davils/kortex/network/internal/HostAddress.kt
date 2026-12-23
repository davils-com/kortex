/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kortex.network.internal

import com.davils.konnect.core.port.Port

private const val MAX_PORT: Int = 65_535
private const val SEPARATOR: Char = ':'
private const val OPENING: Char = '['
private const val CLOSING: Char = ']'
private const val MARKS: String = ".-_"
private const val LITERAL_MARKS: String = ".:%"

internal class HostAddress private constructor(val host: String, private val named: Port?) {
    val authority: String get() = "$OPENING$host$CLOSING".takeIf { SEPARATOR in host } ?: host

    fun port(shared: Port): Port = named ?: shared

    companion object {
        fun parseOrNull(text: String): HostAddress? {
            if (text.startsWith(OPENING)) return bracketed(text)
            val isLiteral = text.count { char -> char == SEPARATOR } > 1
            val host = text.takeIf { isLiteral } ?: text.substringBefore(SEPARATOR)
            return addressOf(host = host, isLiteral = isLiteral, rest = text.removePrefix(host))
        }

        private fun bracketed(text: String): HostAddress? {
            val host = text.substring(1).substringBefore(CLOSING, missingDelimiterValue = "")
            return addressOf(host = host, isLiteral = true, rest = text.substringAfter(CLOSING))
        }

        private fun addressOf(host: String, isLiteral: Boolean, rest: String): HostAddress? {
            val marks = LITERAL_MARKS.takeIf { isLiteral } ?: MARKS
            val isHost = host.isNotEmpty() && host.all { char -> isPlain(char) || char in marks }
            val port = portOf(rest)
            val isPort = rest.isEmpty() || port != null
            return HostAddress(host, port).takeIf { isHost && isPort }
        }

        private fun portOf(rest: String): Port? {
            val digits = rest.removePrefix(SEPARATOR.toString())
            val isNumber = digits.length < rest.length && digits.all { char -> char in '0'..'9' }
            val number = digits.takeIf { isNumber }?.toIntOrNull() ?: return null
            return number.takeIf { value -> value in 1..MAX_PORT }?.let(::Port)
        }

        private fun isPlain(char: Char): Boolean = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9'
    }
}
