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

package com.davils.kortex.authority.internal.api

import com.davils.kore.core.failure.contained
import com.davils.krypt.x509.Certificate
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64

internal fun derOf(text: String): ByteString? {
    val decoded = contained { Base64.Default.decode(text) }
    return decoded.getOrNull()?.let(::ByteString)
}

internal fun textOf(certificate: Certificate): String = Base64.Default.encode(certificate.encoded.toByteArray())
