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

import com.davils.kapi.runtime.core.codec.form.FormUrlEncoding
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.encoding.Base64
import kotlinx.io.bytestring.decodeToString

private const val BASIC: String = "Basic "
private const val ASSERTED: String = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer"
private const val NAME: String = "part"

internal object ProofReader {
    fun read(inquiry: Inquiry, parameters: Parameters): ClientProof? {
        val header = inquiry.authorization
        val client = parameters["client_id"]
        val given = listOfNotNull(header, parameters["client_secret"], parameters["client_assertion"])
        val isBasic = header != null && given.size == 1
        if (isBasic) return basic(header, client)
        val named = client.takeIf { header == null && given.size <= 1 }
        return named?.let { id -> formed(id = id, parameters = parameters, peer = inquiry.peer) }
    }

    private fun formed(id: String, parameters: Parameters, peer: String?): ClientProof {
        val secret = parameters["client_secret"]
        val assertion = parameters["client_assertion"]
        if (secret != null) return ClientProof.Secret(id, SecretText.of(secret))
        return assertion?.let { found -> asserted(id = id, token = found, parameters = parameters) }
            ?: ClientProof.Named(client = id, peer = peer)
    }

    private fun asserted(id: String, token: String, parameters: Parameters): ClientProof {
        val isAsserted = parameters["client_assertion_type"] == ASSERTED
        return ClientProof.Assertion(client = id, token = token.takeIf { isAsserted }.orEmpty())
    }

    private fun basic(header: String, client: String?): ClientProof? {
        val encoded = header.takeIf { found -> found.startsWith(prefix = BASIC, ignoreCase = true) }
        val pair = encoded?.let { found -> Base64.decode(found.drop(BASIC.length).trim()).getOrNull() }
        val text = pair?.decodeToString().orEmpty()
        val id = decoded(text.substringBefore(delimiter = ':', missingDelimiterValue = ""))
        val secret = decoded(text.substringAfter(delimiter = ':', missingDelimiterValue = ""))
        val isSame = client == null || client == id
        if (id == null || secret.isNullOrEmpty() || !isSame) return null
        return ClientProof.Secret(id, SecretText.of(secret))
    }

    private fun decoded(part: String): String? {
        val fields = FormUrlEncoding.decode("$NAME=$part").getOrNull()
        return fields?.singleOrNull()?.second
    }
}
