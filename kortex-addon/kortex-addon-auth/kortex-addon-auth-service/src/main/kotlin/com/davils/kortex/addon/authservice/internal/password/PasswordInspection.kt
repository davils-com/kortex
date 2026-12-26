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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.krypt.core.SecretText
import java.nio.CharBuffer

private const val SHORTEST_PERSONAL: Int = 4
private const val DOMAIN: Char = '@'

internal class PasswordInspection(
    private val rules: PasswordRules,
    private val isKnown: suspend (SecretText) -> Boolean,
) {
    suspend fun problems(password: SecretText, identifiers: List<String>): Set<PasswordProblem> {
        val isBounded = password.length <= rules.maximumLength * 2
        if (!isBounded) return setOf(PasswordProblem.TooLong)
        val length = password.reveal { characters -> Character.codePointCount(characters, 0, characters.size) }
        val isPersonal = rules.isPersonalRefused && containsAny(password, identifiers)
        val isLeaked = isKnown(password)
        return buildSet {
            if (length < rules.minimumLength) add(PasswordProblem.TooShort)
            if (length > rules.maximumLength) add(PasswordProblem.TooLong)
            if (!isWellFormed(password)) add(PasswordProblem.Malformed)
            if (isPersonal) add(PasswordProblem.Personal)
            if (isLeaked) add(PasswordProblem.Known)
        }
    }

    private fun containsAny(password: SecretText, identifiers: List<String>): Boolean {
        val parts = identifiers.flatMap { identifier -> listOf(identifier, identifier.substringBefore(DOMAIN)) }
        val telling = parts.filter { part -> part.length >= SHORTEST_PERSONAL }
        return password.reveal { characters ->
            val text = CharBuffer.wrap(characters)
            telling.any { part -> text.contains(part, ignoreCase = true) }
        }
    }

    private fun isWellFormed(password: SecretText): Boolean = password.reveal { characters ->
        val text = CharBuffer.wrap(characters)
        text.codePoints().noneMatch { point -> Character.getType(point) == Character.SURROGATE.toInt() }
    }
}
