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

package com.davils.kortex.addon.redis.internal

import com.davils.konnect.core.port.Port
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress

private const val MAX_PORT: Int = 65_535

internal fun addressOf(text: String, port: Port = ServerAddress.DEFAULT_PORT): ServerAddress? {
    val isBracketed = text.startsWith('[')
    val isBare = !isBracketed && text.count { character -> character == ':' } > 1
    val split = text.lastIndexOf(':').takeIf { index -> index > text.lastIndexOf(']') && !isBare }
    val name = text.take(split ?: text.length)
    val isClosed = isBracketed == name.endsWith(']')
    val host = Host.parseOrNull(name.removeSurrounding(prefix = "[", suffix = "]")).takeIf { isClosed }
    val given = split?.let { index -> portOf(text.drop(index + 1)) }
    val isPorted = split == null || given != null
    return host?.takeIf { isPorted }?.let { found -> ServerAddress(found, given ?: port) }
}

private fun portOf(text: String): Port? {
    val number = text.takeIf { digits -> digits.all { digit -> digit in '0'..'9' } }?.toIntOrNull()
    return number?.takeIf { found -> found in 1..MAX_PORT }?.let(::Port)
}
