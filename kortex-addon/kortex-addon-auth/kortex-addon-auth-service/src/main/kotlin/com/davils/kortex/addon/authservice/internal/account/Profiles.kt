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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.passkey.Passkeys
import com.davils.kortex.addon.authservice.internal.secret.Sealing
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import kotlinx.io.bytestring.decodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.uuid.Uuid

internal class Profiles(private val database: TenantDatabase, private val sealing: Sealing) {
    suspend fun load(tenant: Uuid, account: Uuid): Outcome<Profile, DatabaseFailure> = database.read(tenant) {
        val factors = Factors(transaction = this, tenant = tenant, account = account)
        val attributes = Attributes(transaction = this, tenant = tenant, account = account)
        Profile(
            identifiers = Accounts(this, tenant).identifiers(account),
            fields = attributes.load().associate { found -> found.name to opened(tenant, account, found) },
            authenticators = factors.list(),
            passkeys = Passkeys(this, tenant).list(account),
            recoveryCodes = factors.recoveryLeft(),
        )
    }

    private suspend fun opened(tenant: Uuid, account: Uuid, attribute: Attribute): JsonElement {
        val purpose = Attribute.purpose(tenant = tenant, account = account, name = attribute.name)
        val opened = attribute.sealed?.let { sealed -> sealing.open(sealed, purpose).getOrNull() }
        val text = attribute.value ?: opened?.decodeToString()
        if (text == null) return JsonNull
        return Json.parseToJsonElement(text)
    }
}
