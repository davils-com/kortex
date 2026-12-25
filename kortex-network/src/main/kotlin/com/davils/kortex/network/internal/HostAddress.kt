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

import com.davils.kapi.runtime.core.destination.IpAddress
import com.davils.konnect.core.port.Port

private const val MAX_PORT: Int = 65_535
private const val SEPARATOR: Char = ':'
private const val OPENING: Char = '['
private const val CLOSING: Char = ']'
private const val MARKS: String = ".-_"
private const val ZONE: Char = '%'
private const val MAX_LENGTH: Int = 253

internal class HostAddress private constructor(val host: String, private val named: Port?) {
    val authority: String get() = "$OPENING$host$CLOSING".takeIf { SEPARATOR in host } ?: host

    fun port(shared: Port): Port = named ?: shared

    companion object {
        fun isHost(text: String): Boolean {
            val address = parseOrNull(text)
            return address != null && address.named == null
        }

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
            val known = host.takeIf { host.length <= MAX_LENGTH && !isLiteral } ?: canonical(host)
            val port = portOf(rest)
            val isPort = rest.isEmpty() || port != null
            return known?.takeIf { isPort && isNamed(known, isLiteral) }?.let { found -> HostAddress(found, port) }
        }

        private fun isNamed(host: String, isLiteral: Boolean): Boolean {
            val zone = host.substringAfter(ZONE, missingDelimiterValue = "0").takeIf { isLiteral } ?: host
            return zone.isNotEmpty() && zone.all { char -> isPlain(char) || char in MARKS }
        }

        private fun canonical(literal: String): String? {
            val address = literal.substringBefore(ZONE)
            val known = IpAddress.parseOrNull(address)?.takeIf { SEPARATOR in address } ?: return null
            return "$known${literal.substring(address.length)}"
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
