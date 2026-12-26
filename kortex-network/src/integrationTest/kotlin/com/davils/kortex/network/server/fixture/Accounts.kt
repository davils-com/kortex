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

package com.davils.kortex.network.server.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.operation.CredentialSource
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.operation.SchemeUse
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kapi.runtime.server.security.Authorization
import com.davils.kapi.runtime.server.security.Authorizer
import com.davils.kapi.runtime.server.security.PresentedCredential
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kore.core.principal.principal
import com.davils.kortex.network.server.AuthorizerContribution
import com.davils.kortex.network.server.CallAuthorizers
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.currentPeer
import com.davils.kapi.runtime.server.operation.Routes as GeneratedRoutes

internal const val ACCOUNT_PATH: String = "/account"
internal const val ACCOUNT_USER: String = "ada"
internal const val CALLER_HEADER: String = "x-caller"
internal const val PEER_HEADER: String = "x-peer"

private const val SCHEME: String = "user"

private val users: Authorizer = Authorizer { attempt ->
    val presented = (attempt.credential as? PresentedCredential.Token)?.run { token.reveal() }
    val granted = Authorization.Granted(principal(ACCOUNT_USER)).takeIf { presented == ACCOUNT_USER }
    granted ?: Authorization.InvalidToken
}

private val routes: GeneratedRoutes = object : GeneratedRoutes {
    private val use = SchemeUse(scheme = SCHEME, source = CredentialSource.Bearer)

    override val operations: List<Operation> = listOf(
        Operation(name = "readAccount", method = "GET", path = ACCOUNT_PATH, security = listOf(listOf(use))) {
            val caller = currentPrincipal()?.id ?: NOBODY
            val peer = currentPeer()?.id ?: NOBODY
            reply(200) {
                header(name = CALLER_HEADER, value = caller)
                header(name = PEER_HEADER, value = peer)
            }
        },
    )
}

internal fun accounts(exposures: Set<Exposure>): Addon<UnconfiguredBuilder, Unconfigured, String> =
    createAddon(id = "com.acme.accounts") {
        extend(Routes, RouteContribution(setOf(Exposure.Public, Exposure.Mesh), listOf(routes)))
        extend(CallAuthorizers, AuthorizerContribution(SCHEME, users, exposures))
        start { ACCOUNT_PATH }
    }

internal fun rivals(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.rivals") {
    extend(CallAuthorizers, AuthorizerContribution(SCHEME, users))
    start { SCHEME }
}
