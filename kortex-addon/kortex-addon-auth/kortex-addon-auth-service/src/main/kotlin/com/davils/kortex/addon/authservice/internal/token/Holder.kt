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

import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.krypt.jose.JsonValue
import kotlin.time.Instant

internal class Holder(
    val subject: String,
    val client: String,
    val scopes: Set<String>,
    val audiences: Set<String>,
    val facts: List<Pair<String, JsonValue>> = emptyList(),
    val expiresAt: Instant = Instant.DISTANT_FUTURE,
) {
    override fun toString(): String = "Holder($client, $scopes)"

    companion object {
        fun of(grant: Grant, scopes: Set<String>): Holder = Holder(
            subject = "${grant.account}",
            client = grant.client,
            scopes = scopes,
            audiences = grant.audiences,
            facts = keptOf(grant) + (Claims.GRANT to JsonValue.Text("${grant.id}")),
            expiresAt = grant.expiresAt,
        )

        fun factsOf(grant: Grant): List<Pair<String, JsonValue>> {
            val methods = grant.methods.map { method: Method -> JsonValue.Text(method.reference) }
            return listOf(
                Claims.SESSION to JsonValue.Text("${grant.session}"),
                Claims.AUTHENTICATED to JsonValue.Integer(grant.authenticatedAt.epochSeconds),
                Claims.ASSURANCE to JsonValue.Text(grant.assurance.reference),
                Claims.METHODS to JsonValue.Array(methods),
            )
        }

        private fun keptOf(grant: Grant): List<Pair<String, JsonValue>> =
            factsOf(grant).filterNot { (name, _) -> grant.isOffline && name == Claims.SESSION }
    }
}
