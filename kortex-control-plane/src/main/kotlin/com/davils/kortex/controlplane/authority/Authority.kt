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

package com.davils.kortex.controlplane.authority

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.authority.internal.api.CertificatesApi
import com.davils.kortex.controlplane.authority.internal.api.EnrollmentApi
import com.davils.kortex.controlplane.authority.internal.api.TokensApi
import com.davils.kortex.controlplane.authority.internal.api.TrustApi
import com.davils.kortex.controlplane.authority.internal.isRootedIn
import com.davils.kortex.controlplane.authority.internal.issuance.Issuer
import com.davils.kortex.controlplane.authority.internal.issuance.Publisher
import com.davils.kortex.controlplane.authority.internal.issuance.ownRenewal
import com.davils.kortex.controlplane.authority.internal.log
import com.davils.kortex.controlplane.authority.internal.reportOf
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.JournaledRepository
import com.davils.kortex.controlplane.authority.internal.state.Recording
import com.davils.kortex.controlplane.authority.internal.state.Tokens
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.network.api.authority.server.AuthorityCertificatesRoutes
import com.davils.kortex.network.api.authority.server.AuthorityEnrollmentRoutes
import com.davils.kortex.network.api.authority.server.AuthorityTokensRoutes
import com.davils.kortex.network.api.authority.server.AuthorityTrustRoutes
import com.davils.kortex.network.enrollment.renewal.RenewalSchedule
import com.davils.kortex.network.enrollment.renewal.Validity
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.policy.issuancePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlin.time.Clock

private const val CERTIFICATE_INDICATOR: String = "authority_certificate"
private const val UNROOTED: String = "The certificate of the authority does not validate against the federation root"

/**
 * The authority of a mesh: it issues the X.509-SVIDs of the services of its trust domain with a certificate authority
 * of krypt, whose key stays behind the signer of the application, and keeps what it issued, revoked and handed out in
 * etcd through the addon [Etcd], so that every instance of the authority, each with the signer, issues alike.
 *
 * The instance is [IssuingAuthority]. The API of `authority.yaml` is served in four parts: enrollment only on the
 * bootstrap listener, where a service without a certificate trades a single-use join token and a certification request
 * for its first certificate; renewal only on the mesh, for the SPIFFE id the caller calls as; join tokens
 * only on the mesh and only for the admins of its configuration, of which there are none by default, each published
 * as an [AuthorityEvent] without the token; the trust bundle on the
 * mesh and the bootstrap listener, the latest revocation list on the mesh. A certificate is issued only to the holder
 * of the key of a certification request whose signature verifies, for a SPIFFE id of the trust domain; the names of
 * the request are ignored. Join tokens are kept only as a digest under a lease of etcd and consumed in the same
 * transaction that checks them. One instance holds a mutex of etcd under the lease of its session to publish the
 * revocation lists, fencing every list by the revision of that mutex, so that two never publish at once. The own
 * certificate of the service, from [ownCredentials], is renewed by the authority itself; the health indicator
 * `authority_certificate`, an [AuthorityEvent] and the meters `kortex.authority.certificate.*` tell how that goes.
 *
 * @since 1.0.0
 */
public val Authority: Addon<AuthorityBuilder, AuthorityConfiguration, IssuingAuthority> =
    createAddon(id = "com.davils.kortex.authority", configuration = ::AuthorityBuilder) {
        val settings = configuration
        val etcd = requires(Etcd)
        requires(Server)
        val started = CompletableDeferred<IssuingAuthority>()
        val issuing: suspend () -> IssuingAuthority = { started.await() }
        extend(
            Routes,
            RouteContribution(setOf(Exposure.Bootstrap), listOf(AuthorityEnrollmentRoutes(EnrollmentApi(issuing)))),
        )
        val certificates = AuthorityCertificatesRoutes(CertificatesApi(issuing))
        extend(Routes, RouteContribution(setOf(Exposure.Mesh), listOf(certificates)))
        val trust = AuthorityTrustRoutes(TrustApi(authority = issuing, etcd = { etcd.get() }))
        extend(Routes, RouteContribution(setOf(Exposure.Mesh, Exposure.Bootstrap), listOf(trust)))
        val tokens = AuthorityTokensRoutes(TokensApi(issuing))
        extend(Routes, RouteContribution(setOf(Exposure.Mesh), listOf(tokens)))
        extend(EventLogs, EventLog(AuthorityEvent.TOPIC) { event -> log(event) })
        val own = settings.own
        val time = CompletableDeferred<Clock>()
        own?.let { credentials ->
            val certificate = HealthIndicator {
                RenewalSchedule.healthOf(Validity(credentials.certificate), time.await().now())
            }
            extend(HealthIndicators, IndicatorContribution(name = CERTIFICATE_INDICATOR, indicator = certificate))
        }
        start {
            time.complete(clock)
            val report = reportOf(events, logger)
            val material = settings.material()
            val crypto = material.crypto
            val certificate = material.certificate
            val trustDomain = material.trustDomain
            val root = settings.federationRoot
            val isRooted = root == null || isRootedIn(crypto = crypto, certificate = certificate, root = root)
            explained { if (!isRooted) throw StartRefusedException(UNROOTED) }
            val client = etcd.get()
            val repository = JournaledRepository(
                inner = EtcdRepository(client = client, crypto = crypto),
                pause = settings.leadership,
            )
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
            val issuer = Issuer(
                crypto = crypto,
                authority = authority,
                chain = settings.chain,
                validity = settings.validity,
            )
            val instance = IssuingAuthority(
                configuration = settings,
                trustDomain = trustDomain,
                authority = authority,
                issuer = issuer,
                tokens = Tokens(client = client, crypto = crypto, entropy = entropy),
                report = report,
            )
            val publisher = Publisher(
                client = client,
                authority = authority,
                configuration = settings,
                timeSource = timeSource,
            )
            scope.launch(dispatcher) { publisher.run() }
            val recording = Recording(repository = repository, pause = settings.leadership)
            val issuedBefore = settings.recorded + listOfNotNull(own?.certificate)
            scope.launch(dispatcher) { recording.run(issuedBefore) }
            scope.launch(dispatcher) { repository.flush() }
            own?.let { credentials ->
                val renewal = ownRenewal(credentials = credentials, authority = authority)
                scope.launch(dispatcher) { renewal.run() }
            }
            started.complete(instance)
            instance
        }
    }
