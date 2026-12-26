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

import com.davils.krypt.keyset.Keyset
import com.davils.krypt.keyset.KeysetKey
import com.davils.krypt.keyset.Keysets
import kotlin.time.Instant

internal class KeyPlan(private val keysets: Keysets, private val rules: SigningRules) {
    fun isDue(keyset: Keyset, at: Instant): Boolean {
        val chain = chainOf(keyset)
        val signs = listOf(isForeign(keyset, at), isOld(chain, at), isPromotable(keyset, at))
        return signs.any { found -> found } || pastOf(chain, at).isNotEmpty()
    }

    suspend fun next(keyset: Keyset, at: Instant): Keyset = removed(promoted(added(keyset, at), at), at)

    private suspend fun added(keyset: Keyset, at: Instant): Keyset {
        if (isForeign(keyset, at)) return keysets.migrate(keyset, rules.purpose)
        return keyset.takeUnless { isOld(chainOf(keyset), at) } ?: keysets.add(keyset)
    }

    private suspend fun promoted(keyset: Keyset, at: Instant): Keyset {
        val current = chainOf(keyset).currentAt(at)
        return keyset.takeUnless { isPromotable(keyset, at) } ?: keysets.promote(keyset, current.id)
    }

    private suspend fun removed(keyset: Keyset, at: Instant): Keyset {
        val past = pastOf(chainOf(keyset), at)
        val left = past.fold(keyset) { found, key -> keysets.destroy(found, key.id) }
        return keysets.prune(left)
    }

    private fun isForeign(keyset: Keyset, at: Instant): Boolean {
        val newest = chainOf(keyset).keys.last()
        return keyset.purpose != rules.purpose && newest.createdAt + rules.lead <= at
    }

    private fun isOld(chain: KeyChain, at: Instant): Boolean = chain.keys.last().createdAt + rules.age <= at

    private fun isPromotable(keyset: Keyset, at: Instant): Boolean =
        chainOf(keyset).currentAt(at).createdAt > keyset.primary.createdAt

    private fun pastOf(chain: KeyChain, at: Instant): List<KeysetKey> {
        val current = chain.currentAt(at)
        val successions = chain.keys.zipWithNext()
        val past = successions.filter { (key, successor) ->
            val isOver = successor.createdAt + rules.lead + rules.overlap <= at
            key.createdAt < current.createdAt && isOver
        }
        return past.map { (key, _) -> key }
    }

    private fun chainOf(keyset: Keyset): KeyChain = KeyChain(keyset, rules.lead)
}
