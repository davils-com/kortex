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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.internal.store.Recent
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.krypt.keyset.Keyset
import com.davils.krypt.keyset.KeysetFailure
import com.davils.krypt.keyset.Keysets
import com.davils.krypt.keyset.kms.KeyManagementService
import com.davils.krypt.keyset.store.KeysetVault
import com.davils.krypt.primitive.Crypto
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val lifetime: Duration = 30.seconds

internal class SigningKeys(
    private val database: TenantDatabase,
    private val kms: KeyManagementService,
    private val rules: SigningRules,
    private val clock: Clock,
    crypto: Crypto,
) {
    private val keysets: Keysets = Keysets(crypto)
    private val plan: KeyPlan = KeyPlan(keysets, rules)
    private val known: Recent<Uuid, KeyChain> = Recent(clock, lifetime)

    suspend fun of(tenant: Uuid): Outcome<KeyChain, KeysetFailure> {
        val fresh = known[tenant]
        if (fresh != null) return Outcome.Success(fresh)
        return opened(tenant).map { keyset -> remembered(tenant, keyset) }
    }

    suspend fun rotate(tenant: Uuid): Outcome<Boolean, KeysetFailure> {
        val stored = vaultOf(tenant).load(nameOf(tenant))
        if (stored.failureOrNull() == KeysetFailure.Missing) return Outcome.Success(false)
        return stored.flatMap { keyset -> rotated(tenant, keyset) }
    }

    private suspend fun rotated(tenant: Uuid, keyset: Keyset): Outcome<Boolean, KeysetFailure> {
        if (!plan.isDue(keyset, clock.now())) return Outcome.Success(false)
        val changed = vaultOf(tenant).update(nameOf(tenant)) { found -> plan.next(found, clock.now()) }
        return changed.map { found ->
            val _ = remembered(tenant, found)
            true
        }
    }

    private suspend fun opened(tenant: Uuid): Outcome<Keyset, KeysetFailure> {
        val vault = vaultOf(tenant)
        val name = nameOf(tenant)
        val stored = vault.load(name)
        if (stored.failureOrNull() != KeysetFailure.Missing) return stored
        val created = vault.create(name, rules.purpose)
        return created.takeUnless { found -> found.failureOrNull() == KeysetFailure.Conflict } ?: vault.load(name)
    }

    private fun remembered(tenant: Uuid, keyset: Keyset): KeyChain {
        val chain = KeyChain(keyset, rules.lead)
        known.remember(tenant, chain)
        return chain
    }

    private fun nameOf(tenant: Uuid): String = "tokens/$tenant"

    private fun vaultOf(tenant: Uuid): KeysetVault =
        KeysetVault(keysets = keysets, repository = StoredKeysets(database, tenant), kms = kms)
}
