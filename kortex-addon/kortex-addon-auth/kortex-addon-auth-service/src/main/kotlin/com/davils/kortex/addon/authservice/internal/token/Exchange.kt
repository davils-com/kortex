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

package com.davils.kortex.addon.authservice.internal.token

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.agent.Actor
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwt.JwtClaims
import kotlin.time.Instant

private const val MOST_ACTORS: Int = 5

internal class Exchange(private val reader: TokenReader, private val liveness: Liveness) {
    suspend fun exchanged(
        transaction: Transaction,
        actor: Actor,
        token: String,
        audiences: Set<String>,
        narrowed: (Set<String>) -> Set<String>? = { granted -> granted },
    ): Outcome<Holder, OAuthFault> {
        val claims = reader.read(token, setOf(actor.audience))
        val isAlive = claims != null && liveness.isAlive(transaction, claims)
        if (!isAlive) return Outcome.Failure(refused)
        return passed(claims = claims, actor = actor, scopes = narrowed(claims.scopes()), audiences = audiences)
    }

    private fun passed(
        claims: JwtClaims,
        actor: Actor,
        scopes: Set<String>?,
        audiences: Set<String>,
    ): Outcome<Holder, OAuthFault> {
        if (scopes == null) return Outcome.Failure(Scopes.refused)
        val isAimed = audiences.isNotEmpty() && actor.targets.containsAll(audiences)
        val holder = Outcome.Success(holderOf(claims = claims, actor = actor, scopes = scopes, audiences = audiences))
        val passed = Outcome.Failure(tooLong).takeIf { actorsOf(claims).size >= MOST_ACTORS } ?: holder
        return passed.takeIf { isAimed } ?: Outcome.Failure(Scopes.foreign)
    }

    private fun holderOf(claims: JwtClaims, actor: Actor, scopes: Set<String>, audiences: Set<String>): Holder {
        val former = claims[Claims.ACTOR]?.let { found -> Claims.ACTOR to found }
        val chain = JsonValue.Object(listOfNotNull(Claims.SUBJECT to JsonValue.Text(actor.id), former))
        val kept = Claims.kept.mapNotNull { name -> claims[name]?.let { value -> name to value } }
        val party = claims.text(Claims.PARTY) ?: claims.told(Claims.CLIENT)
        return Holder(
            subject = claims.told(Claims.SUBJECT),
            client = actor.id,
            scopes = scopes,
            audiences = audiences,
            facts = kept + (Claims.ACTOR to chain) + (Claims.PARTY to JsonValue.Text(party)),
            expiresAt = claims.expiresAt ?: Instant.DISTANT_PAST,
        )
    }

    private fun actorsOf(claims: JwtClaims): List<JsonValue.Object> =
        generateSequence(claims[Claims.ACTOR] as? JsonValue.Object) { actor ->
            actor[Claims.ACTOR] as? JsonValue.Object
        }.toList()

    private companion object {
        private val refused: OAuthFault = OAuthFault.request("The subject_token is not valid here")
        private val tooLong: OAuthFault = OAuthFault.request("The token passed through too many agents")
    }
}
