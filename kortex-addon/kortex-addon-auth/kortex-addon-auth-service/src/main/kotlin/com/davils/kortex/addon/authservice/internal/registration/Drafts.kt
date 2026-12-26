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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.internal.account.Attribute
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.uuid.Uuid

internal class Drafts(private val tools: Toolbox, private val tenant: Uuid) {
    suspend fun draft(request: RegistrationRequest, identifiers: List<Identifier>, values: List<FieldValue>): Draft? {
        val password = tools.passwords.hash(request.password) ?: return null
        val account = tools.ids.next()
        return Draft(
            account = account,
            identifiers = identifiers,
            attributes = values.map { value -> attributeOf(account, value) },
            password = password,
            invitation = request.invitation?.let { token -> tools.tokens.digestOrNull(token) },
        )
    }

    private suspend fun attributeOf(account: Uuid, value: FieldValue): Attribute {
        val field = value.field
        val text = "${value.value}"
        val purpose = Attribute.purpose(tenant = tenant, account = account, name = field.name)
        val sealed = text.takeIf { field.isSealed }?.let { plain ->
            tools.sealing.seal(plain.encodeToByteString(), purpose)
        }
        val indexed = "attribute $tenant ${field.name} ${value.comparable}".takeIf { field.isUnique }
        return Attribute(
            name = field.name,
            value = text.takeUnless { field.isSealed },
            sealed = sealed,
            digest = indexed?.let { data -> digestOf(data) },
        )
    }

    private suspend fun digestOf(data: String): ByteString =
        tools.crypto.macs.mac(key = tools.index.key, data = data.encodeToByteString())
}
