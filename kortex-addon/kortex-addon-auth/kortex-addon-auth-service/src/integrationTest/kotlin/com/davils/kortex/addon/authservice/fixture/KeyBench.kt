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
import com.davils.kortex.addon.authservice.internal.key.KeyChain
import com.davils.kortex.addon.authservice.internal.key.SealingKms
import com.davils.kortex.addon.authservice.internal.key.SigningKeys
import com.davils.kortex.addon.authservice.internal.key.SigningRules
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.JwkSet
import com.davils.krypt.primitive.Crypto
import io.kotest.matchers.nulls.shouldNotBeNull

internal class KeyBench private constructor(val bench: LoginBench, val storage: AuthDatabase) {
    val crypto: Crypto = bench.tools.crypto

    fun keys(rules: SigningRules = SigningRules()): SigningKeys = SigningKeys(
        database = bench.tenants,
        kms = SealingKms(bench.tools.sealing),
        rules = rules,
        clock = bench.clock,
        crypto = crypto,
    )

    suspend fun chain(keys: SigningKeys): KeyChain {
        val chain = keys.of(bench.tenantId)
        return chain.getOrNull().shouldNotBeNull()
    }

    suspend fun signer(keys: SigningKeys): String? {
        val signer = chain(keys).signerAt(bench.clock.now())
        return signer.key.keyId
    }

    suspend fun published(keys: SigningKeys): List<String?> {
        val set: JwkSet = chain(keys).published(JsonWebKeys(crypto))
        return set.keys.map { key -> key.keyId }
    }

    suspend fun rotate(keys: SigningKeys): Boolean? = keys.rotate(bench.tenantId).getOrNull()

    companion object {
        suspend fun serve(block: suspend (KeyBench) -> Unit) {
            val storage = AuthDatabase(Servers.shared())
            storage.migrated { database -> block(KeyBench(LoginBench.of(database), storage)) }
        }
    }
}
