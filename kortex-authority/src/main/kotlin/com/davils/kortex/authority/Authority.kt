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

package com.davils.kortex.authority

import com.davils.kapi.runtime.server.mount
import com.davils.kortex.authority.api.server.AuthorityCertificatesRoutes
import com.davils.kortex.authority.api.server.AuthorityEnrollmentRoutes
import com.davils.kortex.authority.api.server.AuthorityTrustRoutes
import com.davils.kortex.authority.internal.api.CertificatesApi
import com.davils.kortex.authority.internal.api.EnrollmentApi
import com.davils.kortex.authority.internal.api.TrustApi
import com.davils.kortex.authority.internal.issuance.Issuer
import com.davils.kortex.authority.internal.issuance.Publisher
import com.davils.kortex.authority.internal.state.Recording
import com.davils.kortex.authority.internal.state.StoreRepository
import com.davils.kortex.authority.internal.state.Tokens
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.server.Exposure
import com.davils.kortex.server.RouteContribution
import com.davils.kortex.server.Routes
import com.davils.kortex.store.Store
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.policy.issuancePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.io.bytestring.encodeToByteString

/**
 * The authority of a mesh: it issues the X.509-SVIDs of the services of its trust domain with a certificate authority
 * of krypt, whose key stays behind the signer of the application, and keeps what it issued, revoked and handed out in
 * the plugin [Store] of the service, so that every instance of the authority, each with the signer, issues alike.
 *
 * The instance is [IssuingAuthority]. The API of `authority.yaml` is served in three parts: enrollment only on the
 * bootstrap listener, where a service without a certificate trades a single-use join token and a certification request
 * for its first certificate; renewal only on the mesh, for the SPIFFE id the caller calls as; the trust bundle on the
 * mesh and the bootstrap listener, the latest revocation list on the mesh. A certificate is issued only to the holder
 * of the key of a certification request whose signature verifies, for a SPIFFE id of the trust domain; the names of
 * the request are ignored. Join tokens are kept only as a digest under a lease of the store and consumed in the same
 * transaction that checks them. One instance is elected through a lease of the store to publish the revocation lists,
 * fenced by the key of its leadership, so that two never publish at once.
 *
 * @since 1.0.0
 */
public val Authority: Plugin<AuthorityBuilder, AuthorityConfiguration, IssuingAuthority> =
    createPlugin(name = "authority", configuration = ::AuthorityBuilder) {
        val settings = configuration
        val store = requires(Store)
        val started = CompletableDeferred<IssuingAuthority>()
        val issuing: suspend () -> IssuingAuthority = { started.await() }
        contribute(
            Routes,
            RouteContribution(setOf(Exposure.Bootstrap)) { mount(AuthorityEnrollmentRoutes(EnrollmentApi(issuing))) },
        )
        contribute(
            Routes,
            RouteContribution(setOf(Exposure.Mesh)) { mount(AuthorityCertificatesRoutes(CertificatesApi(issuing))) },
        )
        contribute(
            Routes,
            RouteContribution(setOf(Exposure.Mesh, Exposure.Bootstrap)) {
                mount(AuthorityTrustRoutes(TrustApi(authority = issuing, store = { store.get().client })))
            },
        )
        start {
            val material = settings.material()
            val crypto = material.crypto
            val certificate = material.certificate
            val trustDomain = material.trustDomain
            val client = store.get().client
            val repository = StoreRepository(client = client, crypto = crypto)
            val policy = issuancePolicy {
                uriPrefixes(trustDomain.id.text + "/")
                maximumValidity = settings.validity
            }
            val authority = CertificateAuthority(
                crypto = crypto,
                certificate = certificate,
                signer = material.signer,
                repository = repository,
                policy = policy,
            )
            val issuedBefore = listOf(
                certificate,
            ).filterNot { found -> settings.anchors.any { anchor -> anchor.encoded == found.encoded } }
            val issuer = Issuer(
                crypto = crypto,
                authority = authority,
                chain = issuedBefore + settings.intermediates,
                validity = settings.validity,
            )
            val instance = IssuingAuthority(
                configuration = settings,
                trustDomain = trustDomain,
                authority = authority,
                issuer = issuer,
                tokens = Tokens(client = client, crypto = crypto, entropy = entropy),
            )
            val publisher = Publisher(
                client = client,
                authority = authority,
                configuration = settings,
                timeSource = timeSource,
                member = identity.instance.toString().encodeToByteString(),
            )
            scope.launch(dispatcher) { publisher.run() }
            val recording = Recording(repository = repository, pause = settings.leadership)
            scope.launch(dispatcher) { recording.run(settings.recorded) }
            started.complete(instance)
            instance
        }
    }
