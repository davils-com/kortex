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

package com.davils.kortex.fixture.pki

import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer

private val protocols: List<String> = listOf("h2", "http/1.1")

public suspend fun TestPki.meshServer(service: String): TlsContext =
    context(role = TlsRole.Server, identity = svid(service)) {
        clientAuthentication = ClientAuthentication.Required
        authorizer = SpiffeAuthorizer.trustDomains(bundles, trustDomain)
        applicationProtocols = protocols
    }

public suspend fun TestPki.meshClient(service: String, peer: String): TlsContext =
    context(role = TlsRole.Client, identity = svid(service)) {
        isHostnameVerified = false
        authorizer = SpiffeAuthorizer.ids(bundles, idOf(peer))
        applicationProtocols = protocols
    }
