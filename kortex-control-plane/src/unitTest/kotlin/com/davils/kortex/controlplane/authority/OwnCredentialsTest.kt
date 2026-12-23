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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.controlplane.authority

import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.SilentSigner
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.intermediateOf
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.internal.log
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.core.Service
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.server.UnboundServer
import com.davils.kortex.testing.withTestService
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.tls.ClientAuthentication
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SPEC_TIMEOUT: Long = 60_000L
private const val AUTHORITY: String = "authority"

private val patience = 20.seconds
private val poll = 20.milliseconds
private val brief = 2.minutes
private val start: Instant = Instant.fromEpochSeconds(1_800_000_000L)

private val Indicators = createAddon<List<IndicatorContribution>>(id = "com.davils.kortex.test.indicators") {
    val extensions = serviceExtensions()
    start { extensions.get().healthIndicators }
}

private fun AuthorityBuilder.describe(root: Root, signer: Signer = root.signer, validity: Duration = brief) {
    crypto = root.crypto
    certificate = root.certificate
    this.signer = signer
    trustDomain = TRUST_DOMAIN
    this.validity = validity
}

private suspend fun <R> withOwn(
    root: Root,
    own: OwnCredentials,
    signer: Signer = root.signer,
    block: suspend (Service) -> R,
): R = withMemoryEtcd { etcd ->
    withTestService(configure = {
        kaddon {
            install(Indicators)
            install(UnboundServer)
            install(Etcd) { memory(etcd) }
            install(Authority) {
                describe(root, signer)
                this.own = own
            }
        }
    }, block = block)
}

private suspend fun until(condition: suspend () -> Boolean) {
    withTimeout(patience) { while (!condition()) delay(poll) }
}

class OwnCredentialsTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the credentials of the service of an authority") {
        test("name the service in the trust domain and demand certificates on the mesh only") {
            val root = rootOf()
            val own = ownCredentials(service = AUTHORITY) { describe(root) }
            own.subject shouldBe TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, AUTHORITY)
            own.certificate.issuer shouldBe root.certificate.subject
            own.mesh.configuration.clientAuthentication shouldBe ClientAuthentication.Required
            own.bootstrap.configuration.clientAuthentication shouldBe ClientAuthentication.None
            listOf(own.mesh, own.bootstrap, own.client).forEach { context ->
                context.configuration.identities
                    .single()
                    .certificate shouldBe own.certificate
            }
            own.toString() shouldStartWith "OwnCredentials(${own.subject}, until="
        }

        test("carry the certificates between the authority and its anchors") {
            val federation = rootOf()
            val cell = federation.intermediateOf()
            val own = ownCredentials(service = AUTHORITY, peers = setOf("other.test")) {
                describe(cell)
                anchors = listOf(federation.certificate)
            }
            val identity = own.mesh.configuration.identities
                .single()
            identity.chain.map { certificate -> certificate.encoded } shouldBe
                listOf(own.certificate.encoded, cell.certificate.encoded)
        }

        test("are refused for a description that is not valid") {
            shouldThrow<ValidationException> { ownCredentials(service = AUTHORITY) { } }
        }

        test("must belong to the trust domain of the authority") {
            val root = rootOf()
            val own = ownCredentials(service = ORDERS) {
                describe(root)
                trustDomain = "foreign.test"
            }
            val builder = AuthorityBuilder()
            builder.describe(root)
            builder.own = own
            val refused = shouldThrow<ValidationException> { builder.build() }
            refused.report.violations.map { violation -> violation.code } shouldBe listOf(ViolationCodes.MISMATCH)
            shouldThrow<IllegalStateException> { builder.own = null }
        }
    }

    context("an authority with the credentials of its service") {
        test("renews them before they expire, records the new certificate and stays ready") {
            val root = rootOf()
            val own = ownCredentials(service = AUTHORITY) { describe(root) }
            val first = own.certificate
            withOwn(root, own) { service ->
                until { own.certificate.serialNumber != first.serialNumber }
                val authority = checkNotNull(service.addon(Authority))
                until { authority.revoke(first.serialNumber).getOrNull() != null }
                until { authority.revoke(own.certificate.serialNumber).getOrNull() != null }
                val indicators = checkNotNull(service.addon(Indicators))
                val indicator = indicators.single { found -> found.name == "authority_certificate" }
                val health = indicator.indicator.check()
                health.status shouldBe HealthStatus.Up
            }
            own.certificate.serialNumber shouldNotBe first.serialNumber
        }

        test("keeps the certificate in use while its signer does not answer") {
            val root = rootOf()
            val own = ownCredentials(service = AUTHORITY) { describe(root) }
            val first = own.certificate
            withOwn(root, own, signer = SilentSigner(root.signer)) { service ->
                val failed = AtomicInt(0)
                val topic = service.host.events[AuthorityEvent.TOPIC]
                topic.consume(name = "failures") { handle { failed.incrementAndFetch() } }
                until { failed.load() > 1 }
            }
            own.certificate shouldBe first
        }
    }

    context("the events of the own certificate") {
        test("are logged by how bad they are and name only times and counts") {
            val events = listOf(
                AuthorityEvent.OwnCertificateRenewed(start),
                AuthorityEvent.OwnCertificateRenewalFailed(attempt = 2, remaining = -1.hours),
                AuthorityEvent.OwnCertificateExpired(start),
            )
            val logs = Logs()
            events.forEach { event -> logs.log(event) }
            logs.entries.map { entry -> entry.first } shouldBe listOf(LogLevel.Info, LogLevel.Warn, LogLevel.Error)
            events.map { event -> event.toString() } shouldBe listOf(
                "OwnCertificateRenewed(notAfter=$start)",
                "OwnCertificateRenewalFailed(attempt=2, remaining=0s)",
                "OwnCertificateExpired(notAfter=$start)",
            )
        }
    }
})
