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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.krypt.core.SecretText
import kotlin.time.Duration.Companion.days

internal object Cookies {
    const val SESSION: String = "__Host-kortex-session"
    const val DEVICE: String = "__Host-kortex-device"
    private const val FLAGS: String = "Path=/; Secure; HttpOnly; SameSite=Strict"
    private val remembered: Long = 365.days.inWholeSeconds

    val noSession: String = "$SESSION=; Max-Age=0; $FLAGS"

    fun session(token: SecretText): String = "$SESSION=${shown(token)}; $FLAGS"

    fun device(token: SecretText): String = "$DEVICE=${shown(token)}; Max-Age=$remembered; $FLAGS"

    fun read(headers: List<String>, name: String): SecretText? {
        val pairs = headers.flatMap { header -> header.split(';') }
        val trimmed = pairs.map(String::trim)
        val named = trimmed.filter { pair -> pair.startsWith("$name=") }
        val pair = named.singleOrNull().orEmpty()
        val value = pair.substringAfter(delimiter = '=', missingDelimiterValue = "")
        return value.takeIf(String::isNotEmpty)?.let { text -> SecretText.of(text) }
    }

    private fun shown(token: SecretText): String = token.reveal { text -> text.concatToString() }
}
