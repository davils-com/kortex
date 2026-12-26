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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authguard.internal.token

import com.davils.kapi.runtime.server.security.Authorization
import com.davils.kapi.runtime.server.security.AuthorizationAttempt
import com.davils.kapi.runtime.server.security.Authorizer
import com.davils.kapi.runtime.server.security.PresentedCredential
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.principal.Principal
import com.davils.kortex.addon.authguard.internal.running.OpenGuard
import com.davils.kortex.addon.authguard.permission.Decision
import com.davils.kortex.addon.authguard.permission.DecisionReason

internal class TokenAuthorizer(private val opened: suspend () -> OpenGuard) : Authorizer {
    override suspend fun authorize(attempt: AuthorizationAttempt): Authorization {
        val guard = opened()
        val token = (attempt.credential as? PresentedCredential.Token)?.token
        val address = guard.watch.address.orEmpty()
        val checked = token?.let { text -> guard.checks.check(token = text.reveal(), address = address) }
        val decision = Decisions.UNAVAILABLE.takeIf { address.isEmpty() }
            ?: Decisions.INVALID.takeIf { checked == null || checked.expiresAt <= guard.clock.now() }
            ?: Decisions.ENDED.takeIf { checked?.let(guard.watch::isEnded) == true }
        val principal = checked?.takeIf { decision == null }?.let { found ->
            Callers.at(found.principal, guard.addresses.of(attempt.request))
        }
        val refused = principal?.let { found -> refusedOf(guard, attempt.scopes, found) }.orEmpty()
        val result = decision
            ?: Decisions.UNAVAILABLE.takeIf { refused.any { found -> found.reason == DecisionReason.Unavailable } }
            ?: Decisions.FORBIDDEN.takeIf { refused.any { found -> found.reason != DecisionReason.Unproven } }
            ?: Decisions.UNPROVEN.takeIf { refused.isNotEmpty() }
            ?: Decisions.GRANTED
        guard.decisions.count(result)
        return answerOf(result, principal, refused.mapTo(LinkedHashSet(), Decision::permission))
    }

    private suspend fun refusedOf(guard: OpenGuard, demanded: Set<String>, principal: Principal): List<Decision> {
        val caller = checkNotNull(Callers.callerOf(principal))
        val address = Callers.addressOf(principal)
        return demanded.mapNotNull { name ->
            val isScope = name in guard.judge.catalog.scopes
            val scope = Permits.missing(scopes = caller.scopes, demanded = setOf(name)).takeIf { isScope }
            val outside = scope?.firstOrNull()?.let { missing -> Decision(missing, DecisionReason.OutOfScope) }
            val decision = guard.judge.takeUnless { isScope }?.early(name, caller, address)
            decision?.let(guard.verdicts::count)
            outside ?: decision?.takeUnless(Decision::isAllowed)
        }
    }

    private fun answerOf(decision: String, principal: Principal?, missing: Set<String>): Authorization {
        val granted = principal?.takeIf { decision == Decisions.GRANTED }
        return granted?.let { found -> Authorization.Granted(found) }
            ?: Authorization.Forbidden(missing).takeIf { decision == Decisions.FORBIDDEN }
            ?: unavailable.takeIf { decision == Decisions.UNAVAILABLE }
            ?: unproven.takeIf { decision == Decisions.UNPROVEN }
            ?: Authorization.InvalidToken
    }

    companion object {
        const val SCHEME: String = "auth"
        private val unavailable: Authorization = Authorization.Denied(
            error = "temporarily_unavailable",
            description = "The token cannot be checked at the moment",
        )
        private val unproven: Authorization = Authorization.Denied(
            error = "insufficient_user_authentication",
            description = "The user has to sign in again, more strongly or more recently",
        )
    }
}
