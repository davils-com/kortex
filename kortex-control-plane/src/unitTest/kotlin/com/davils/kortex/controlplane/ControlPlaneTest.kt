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

package com.davils.kortex.controlplane

import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.Impact
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.fleetOf
import com.davils.kortex.controlplane.fixture.policyOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.core.Service
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.server.UnboundServer
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.client.Clients
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val TOO_MANY_ZONES: Int = 65

private fun refusalsOf(configure: ControlPlaneBuilder.() -> Unit): List<String> {
    val builder = ControlPlaneBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() }
}

private const val SPEC_TIMEOUT: Long = 60_000L
private const val OBSERVER: String = "observer"

private const val LEADING_PATIENCE: Long = 20_000L
private const val LEADING_POLL: Long = 50L

private val Indicators = createAddon<List<IndicatorContribution>>(id = "com.acme.indicators") {
    val extensions = serviceExtensions()
    start { extensions.get().healthIndicators }
}

class ControlPlaneTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the description of a control plane") {
        test("needs a trust domain, admins of it and durations within their ranges") {
            refusalsOf { } shouldBe listOf("trustDomain")
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                admin("spiffe://foreign.test/service/operator", "not an id")
                instanceTtl = Duration.ZERO
                leadership = ControlPlaneBuilder.MAX_LEADERSHIP + 1.milliseconds
            } shouldContainExactlyInAnyOrder listOf("admins", "instanceTtl", "leadership")
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                admin(OPERATOR)
                instanceTtl = ControlPlaneBuilder.MAX_INSTANCE_TTL
                leadership = ControlPlaneBuilder.MIN_LEADERSHIP
            } shouldBe emptyList()
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                instanceTtl = ControlPlaneBuilder.MAX_INSTANCE_TTL + 1.milliseconds
                leadership = Duration.ZERO
                maxInstances = ControlPlaneBuilder.MAX_INSTANCES + 1
                maxWatches = 0
            } shouldContainExactlyInAnyOrder listOf("instanceTtl", "leadership", "maxInstances", "maxWatches")
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                maxInstances = 0
                maxWatches = ControlPlaneBuilder.MAX_WATCHES + 1
            } shouldContainExactlyInAnyOrder listOf("maxInstances", "maxWatches")
            val unvalidated = ControlPlaneConfiguration(
                trustDomain = null,
                admins = emptySet(),
                instanceTtl = Duration.ZERO,
                leadership = Duration.ZERO,
                cell = "default",
                region = "default",
                zones = emptySet(),
            )
            unvalidated.toString() shouldBe "ControlPlaneConfiguration(, admins=0)"
            shouldThrow<IllegalStateException> { unvalidated.trustDomainOrThrow() }
        }

        test("needs a cell, a region and at most 64 zones that are labels of the domain name system") {
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                cell = "euw1-a"
                region = "euw1"
                zone("zone-a", "zone-b")
            } shouldBe emptyList()
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                cell = "Bad Cell"
                region = ""
                zone("Bad Zone")
            } shouldContainExactlyInAnyOrder listOf("cell", "region", "zones")
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                zone(*Array(TOO_MANY_ZONES) { index -> "zone-$index" })
            } shouldBe listOf("zones")
        }

        test("takes at most eight federation roots, and only with the primitives that validate the bundles") {
            val federation = TestFederation.create()
            val roots = List(ControlPlaneBuilder.MAX_FEDERATION_ROOTS + 1) { federation.certificate }
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                federationRoots = roots
                crypto = federation.crypto
            } shouldBe listOf("federationRoots")
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                federationRoots = listOf(federation.certificate)
            } shouldBe listOf("crypto")
            refusalsOf {
                trustDomain = TRUST_DOMAIN
                federationRoots = listOf(federation.certificate)
                crypto = federation.crypto
            } shouldBe emptyList()
        }

        test("hands out what it describes and refuses every change once evaluated") {
            val builder = ControlPlaneBuilder()
            builder.trustDomain = TRUST_DOMAIN
            builder.admin(OPERATOR)
            val configuration = builder.build()
            listOf(configuration.instanceTtl, configuration.leadership) shouldBe
                listOf(ControlPlaneBuilder.DEFAULT_INSTANCE_TTL, ControlPlaneBuilder.DEFAULT_LEADERSHIP)
            configuration.toString() shouldBe "ControlPlaneConfiguration($TRUST_DOMAIN, admins=1)"
            val described = ControlPlaneBuilder().validate()
            described.errors.size shouldBe 1
            shouldThrow<IllegalStateException> { builder.trustDomain = "" }
            shouldThrow<IllegalStateException> { builder.instanceTtl = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.leadership = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.admin(OPERATOR) }
        }
    }

    context("the addon") {
        test("needs etcd and hands its service the registry to write the first resources with") {
            shouldThrow<ValidationException> {
                withTestService(
                    configure = { kaddon { install(ControlPlane) { trustDomain = TRUST_DOMAIN } } },
                ) { }
            }
            withMemoryEtcd { etcd ->
                withTestService(configure = {
                    kaddon {
                        install(UnboundServer)
                        install(Etcd) { memory(etcd) }
                        install(ControlPlane) { trustDomain = TRUST_DOMAIN }
                        install(Indicators)
                    }
                }) { tested ->
                    registered(tested)
                    val contributed = checkNotNull(tested.addon(Indicators))
                    val federation = contributed.single { contribution -> contribution.name == "federation" }
                    federation.indicator.check().status shouldBe HealthStatus.Up
                    federation.impact shouldBe Impact.Degrading
                }
            }
            val federated = TestFederation.create()
            withMemoryEtcd { etcd ->
                withTestService(configure = {
                    kaddon {
                        install(UnboundServer)
                        install(Etcd) { memory(etcd) }
                        install(Clients) { }
                        install(ControlPlane) {
                            trustDomain = TRUST_DOMAIN
                            federationRoots = listOf(federated.certificate)
                            crypto = federated.crypto
                        }
                        install(Indicators)
                    }
                }) { tested ->
                    val contributed = checkNotNull(tested.addon(Indicators))
                    val federation = contributed.single { contribution -> contribution.name == "federation" }
                    federation.indicator.check().status shouldBe HealthStatus.Up
                }
            }
        }
    }

    context("the failures") {
        test("name themselves") {
            val failures = listOf(
                ControlPlaneFailure.Invalid,
                ControlPlaneFailure.Denied,
                ControlPlaneFailure.Missing,
                ControlPlaneFailure.Conflict,
                ControlPlaneFailure.Indeterminate,
                ControlPlaneFailure.Unavailable,
            )
            failures.map(ControlPlaneFailure::toString) shouldBe
                listOf("Invalid", "Denied", "Missing", "Conflict", "Indeterminate", "Unavailable")
        }
    }
})

private suspend fun registered(tested: Service) {
    val registry = checkNotNull(tested.addon(ControlPlane))
    withTimeout(LEADING_PATIENCE) {
        while (!registry.isLeading) delay(LEADING_POLL)
    }
    registry.toString() shouldContain TRUST_DOMAIN
    val checked2 = registry
        .put(
            roleOf(OBSERVER, ControlPlaneKind.INSTANCES, ControlPlaneVerb.LIST),
        )
    checkNotNull(checked2.getOrNull()).metadata.name shouldBe OBSERVER
    val checked1 = registry
        .put(
            bindingOf(name = "observe", role = OBSERVER, subject = OPERATOR),
        )
    checked1.failureOrNull() shouldBe null
    registry.put(policyOf("policy")).failureOrNull() shouldBe null
    val fleet = checkNotNull(registry.put(fleetOf(replicas = 3, minReady = 2)).getOrNull())
    registry.put(fleet.copy(replicas = 1)).failureOrNull() shouldBe ControlPlaneFailure.Invalid
    val counted = checkNotNull(registry.fleets().getOrNull()).single()
    counted.metadata.name shouldBe ORDERS
    registry.endpoints(ORDERS).getOrNull() shouldBe emptyList()
    registry.instances().getOrNull() shouldBe emptyList()
    registry.configuration.trustDomain?.name shouldBe TRUST_DOMAIN
}
