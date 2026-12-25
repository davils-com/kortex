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

package com.davils.kortex.agent.internal

import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.PeerAuthorizer
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val SESSION_TIMEOUT: Duration = 10.minutes

private val protocols: List<String> = listOf("h2", "http/1.1")

internal class MeshContexts(
    private val crypto: Crypto,
    private val identity: Identity,
    private val trusted: List<Certificate>,
) {
    fun server(authorizer: PeerAuthorizer): TlsContext = contextOf(TlsRole.Server, authorizer)

    fun client(authorizer: PeerAuthorizer): TlsContext = contextOf(TlsRole.Client, authorizer)

    private fun contextOf(role: TlsRole, authorizer: PeerAuthorizer): TlsContext {
        val isServer = role == TlsRole.Server
        val configuration = tls(role, crypto) {
            trust {
                anchors = trusted.map(TrustAnchor::of)
                revocation = RevocationMode.Off
                isSystemIncluded = false
            }
            identities = listOf(identity)
            applicationProtocols = protocols
            sessionTimeout = SESSION_TIMEOUT
            this.authorizer = authorizer
            if (isServer) clientAuthentication = ClientAuthentication.Required
            if (!isServer) isHostnameVerified = false
        }
        return TlsContext(configuration)
    }
}
