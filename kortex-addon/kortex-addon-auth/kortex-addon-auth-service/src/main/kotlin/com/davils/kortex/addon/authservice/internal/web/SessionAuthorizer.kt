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

import com.davils.kapi.runtime.server.security.Authorization
import com.davils.kapi.runtime.server.security.AuthorizationAttempt
import com.davils.kapi.runtime.server.security.Authorizer
import com.davils.kapi.runtime.server.security.PresentedCredential
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.Principal
import com.davils.krypt.core.SecretText

internal class SessionAuthorizer(private val desks: suspend () -> Desks) : Authorizer {
    override suspend fun authorize(attempt: AuthorizationAttempt): Authorization {
        val credential = attempt.credential as? PresentedCredential.Key ?: return Authorization.Unknown
        val opened = desks().open(attempt.request.tenant)
        val caller = opened.getOrNull()?.let { desk -> callerOf(desk, SecretText.of(credential.key.reveal())) }
        return caller.granted()
    }

    private fun Principal?.granted(): Authorization {
        if (this == null) return Authorization.Unknown
        return Authorization.Granted(this)
    }

    private suspend fun callerOf(desk: Desk, token: SecretText): Principal? {
        val session = desk.resume(token).getOrNull()
        return session?.let { found -> Sitting.of(found, desk.tenant) }
    }

    companion object {
        const val SCHEME: String = "session"
    }
}
