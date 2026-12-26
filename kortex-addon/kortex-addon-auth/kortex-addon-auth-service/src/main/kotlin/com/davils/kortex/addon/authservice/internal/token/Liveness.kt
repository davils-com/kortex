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

import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.jose.jwt.JwtClaims
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal class Liveness(private val tenant: Uuid, private val rules: SessionRules, private val clock: Clock) {
    suspend fun isAlive(transaction: Transaction, claims: JwtClaims): Boolean {
        val at = clock.now()
        val session = claims.id(Claims.SESSION)
        val grant = claims.id(Claims.GRANT)
        val sessions = Sessions(transaction = transaction, tenant = tenant, rules = rules)
        val isOpen = session == null || sessions.isAlive(session, at)
        return isOpen && (grant == null || Grants(transaction, tenant).isAlive(grant, at))
    }
}
