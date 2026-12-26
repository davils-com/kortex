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

package com.davils.kortex.addon.authservice.internal.account

import com.davils.kore.core.failure.isolated
import java.net.IDN

private const val AT: Char = '@'
private const val LONGEST_EMAIL: Int = 254
private const val LONGEST_LOCAL: Int = 64
private val username: Regex = Regex("[a-z0-9](?:[a-z0-9._-]{0,62}[a-z0-9])?")
private val local: Regex = Regex("""[^\s\p{Cntrl}@"(),:;<>\[\]\\]+""")
private val domain: Regex = Regex("""(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?""")
private val phone: Regex = Regex("""\+[1-9][0-9]{6,14}""")

internal class Identifier private constructor(val kind: IdentifierKind, val value: String, val lookup: String) {
    override fun equals(other: Any?): Boolean = other is Identifier && kind == other.kind && lookup == other.lookup

    override fun hashCode(): Int = listOf(kind, lookup).hashCode()

    override fun toString(): String = "Identifier($kind)"

    companion object {
        fun of(kind: IdentifierKind, text: String): Identifier? {
            if (text.length > LONGEST_EMAIL) return null
            val typed = text.trim()
            val lookup = when (kind) {
                IdentifierKind.Username -> typed.lowercase().takeIf(username::matches)
                IdentifierKind.Email -> emailOf(typed)
                IdentifierKind.Phone -> typed.filterNot { character -> character in " -/()" }.takeIf(phone::matches)
            }
            return lookup?.let { found -> Identifier(kind = kind, value = typed, lookup = found) }
        }

        fun guess(text: String): Identifier? = IdentifierKind.entries.firstNotNullOfOrNull { kind -> of(kind, text) }

        private fun emailOf(text: String): String? {
            val name = text.substringBeforeLast(AT, missingDelimiterValue = "").lowercase()
            val host = isolated { IDN.toASCII(text.substringAfterLast(AT), IDN.USE_STD3_ASCII_RULES) }
            val ascii = host.getOrDefault("").lowercase()
            val isName = name.length <= LONGEST_LOCAL && local.matches(name)
            val email = "$name$AT$ascii"
            return email.takeIf { isName && domain.matches(ascii) && email.length <= LONGEST_EMAIL }
        }
    }
}
