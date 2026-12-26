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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.configuration.KeyRing
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet

internal fun ringOf(vararg ids: String): KeyRing =
    checkNotNull(KeyRing.parse(SecretText.of(ringTextOf(*ids))).getOrNull())

internal fun ringTextOf(vararg ids: String): String {
    val lines = ids.map { id ->
        val bytes = ByteArray(KeyRing.KEY_BYTES) { index -> (id.hashCode() + index).toByte() }
        "$id ${Base64.encode(bytes = bytes, alphabet = Base64Alphabet.Url, padding = false)}"
    }
    return lines.joinToString("\n")
}
