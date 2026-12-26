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

package com.davils.kortex.addon.authservice.internal.oauth

import com.davils.kapi.runtime.core.codec.form.FormUrlEncoding
import com.davils.kortex.addon.authservice.internal.configuration.isLoopback

private val port: Regex = Regex("^(http://(?:[^/:?\\[]+|\\[::1])):[0-9]{1,5}")

internal object Addresses {
    fun with(address: String, parameters: List<Pair<String, String?>>): String {
        val given = parameters.mapNotNull { (name, value) -> value?.let { found -> name to found } }
        val joint = "&".takeIf { '?' in address } ?: "?"
        return address + joint + FormUrlEncoding.encode(given)
    }

    fun isKnown(address: String, known: List<String>): Boolean {
        val isExact = address in known
        val isLocal = isLoopback(address) && known.any { found -> withoutPort(found) == withoutPort(address) }
        return isExact || isLocal
    }

    private fun withoutPort(address: String): String = port.replace(input = address, replacement = "$1")
}
