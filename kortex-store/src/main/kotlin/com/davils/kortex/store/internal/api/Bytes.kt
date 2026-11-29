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

package com.davils.kortex.store.internal.api

import com.davils.kore.core.failure.contained
import com.davils.kortex.store.Key
import com.davils.kortex.store.Limits
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64

internal fun bytesOf(text: String): ByteString? {
    val decoded = contained { Base64.Default.decode(text) }.getOrNull() ?: return null
    return ByteString(decoded)
}

internal fun keyOf(text: String): Key? = bytesOf(text)?.let(Key::ofOrNull)

internal fun valueOf(text: String): ByteString? = bytesOf(
    text,
)?.takeIf { value -> value.size <= Limits.MAX_VALUE_BYTES }

internal fun textOf(bytes: ByteString): String = Base64.Default.encode(bytes.toByteArray())
