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

package com.davils.kortex.network.server.internal.tls.fixture

import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.Identity
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.PeerAuthorizer
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import java.net.http.HttpClient as JdkHttpClient

private const val H2: String = "h2"
private const val HTTP_1_1: String = "http/1.1"

internal fun serverContext(pki: TestPki, identity: Identity): TlsContext =
    pki.context(role = TlsRole.Server, identity = identity) {
        clientAuthentication = ClientAuthentication.Required
        authorizer = SpiffeAuthorizer.trustDomains(pki.bundles, pki.trustDomain)
        applicationProtocols = listOf(H2, HTTP_1_1)
    }

internal fun clientContext(pki: TestPki, identity: Identity?, authorizer: PeerAuthorizer): TlsContext =
    pki.context(role = TlsRole.Client, identity = identity) {
        isHostnameVerified = false
        this.authorizer = authorizer
        applicationProtocols = listOf(H2, HTTP_1_1)
    }

internal fun expecting(pki: TestPki, service: String): PeerAuthorizer =
    SpiffeAuthorizer.ids(pki.bundles, pki.idOf(service))

internal fun client(context: TlsContext?, version: JdkHttpClient.Version): HttpClient = HttpClient(Java) {
    expectSuccess = true
    engine {
        protocolVersion = version
        config {
            if (context != null) {
                sslContext(context.sslContext)
                sslParameters(context.parameters())
            }
        }
    }
}

internal suspend fun call(
    context: TlsContext?,
    url: String,
    version: JdkHttpClient.Version = JdkHttpClient.Version.HTTP_2,
): HttpResponse {
    val http = client(context, version)
    return http.use { opened -> opened.get(url) }
}
