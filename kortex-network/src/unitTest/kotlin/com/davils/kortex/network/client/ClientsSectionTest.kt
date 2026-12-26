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

package com.davils.kortex.network.client

import com.davils.konfig.core.resolve.Resolution
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.IdentityMaterial
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.SectionProblem
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val CHAIN: String = "mesh/svid.pem"
private const val KEY: String = "mesh/svid.key"
private const val ANCHOR: String = "mesh/bundle.pem"
private const val NAME: String = "orders"
private const val PEER: String = "payments"
private const val HOST: String = "payments.prod.example"
private const val PORT: Int = 19_443
private const val FAILURES: Int = 5
private const val SMALL_RATIO: Double = 0.05
private const val LARGE_MULTIPLIER: Double = 3.0
private const val OVERPROVISIONED: Double = 1.2
private const val FEW_RETRIES: Double = 3.0
private const val PANIC: Double = 0.3
private const val ZONE_ENDPOINTS: Int = 3
private const val TLS_LINE: String = "tls: {identity: {certificates: $CHAIN, key: $KEY}, anchors: [$ANCHOR]}"
private const val TARGETS_LINE: String = "targets:"
private const val DOMAINS_LINE: String = "trustDomains: [${TestPki.TRUST_DOMAIN}]"

private suspend fun materialsOf(pki: TestPki): MemoryMaterials {
    val source = MemoryMaterials()
    source.identity(certificates = CHAIN, key = KEY, identity = pki.svid(NAME))
    source.anchor(name = ANCHOR, anchor = pki.anchor)
    return source
}

private fun Outcome<Configured<ClientsBuilder>, SectionFailure>.configured(): Configured<ClientsBuilder> =
    shouldBeInstanceOf<Outcome.Success<Configured<ClientsBuilder>>>().value

private fun configurationOf(
    configured: Configured<ClientsBuilder>,
    configure: ClientsBuilder.() -> Unit = {},
): ClientsConfiguration {
    val builder = ClientsBuilder()
    configured.applyTo(builder)
    builder.configure()
    return builder.build()
}

class ClientsSectionTest : FunSpec({
    context("the targets in the section clients") {
        test("reach an IPv6 address written in brackets") {
            val text = yamlOf(TARGETS_LINE, "  $PEER: {hosts: ['[fd00::7]:$PORT']}")
            val model = ClientsSection.definition.valueOf(text)
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            val credentials = TestPki.create().meshClient(NAME, peer = PEER)
            val configuration = configurationOf(configured) { tls = credentials }
            val target = configuration.targets.getValue(PEER)
            target.endpoints shouldBe listOf(Endpoint.Mesh("fd00::7", Port(PORT)))
        }

        test("carry the identity they name and refuse what names no service and no port") {
            val text = yamlOf(TARGETS_LINE, "  $PEER: {ipc: $PEER, identity: $NAME}")
            val model = ClientsSection.definition.valueOf(text)
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            configurationOf(configured).identityOf(PEER) shouldBe NAME
            val wrong = yamlOf(TARGETS_LINE, "  $PEER: {hosts: [$HOST], port: 65536, identity: Bad/Name}")
            val refused = ClientsSection.definition.resolutionOf(wrong).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = refused.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder
                listOf(ViolationCodes.INVALID_PORT, ViolationCodes.INVALID_SERVICE)
        }
    }

    context("the resilience in the section clients") {
        test("sets the resilience of the clients and of a target and keeps the defaults of the rest") {
            val text = yamlOf(
                "resilience: {maxAttempts: 2, retryWindow: 20s, minRetriesPerSecond: 3.0, throttleWindow: 30s}",
                TARGETS_LINE,
                "  $PEER: {hosts: [$HOST], resilience: {retryRatio: 0.05, throttleMultiplier: 3.0}}",
            )
            val model = ClientsSection.definition.valueOf(text)
            val pki = TestPki.create()
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            val credentials = pki.meshClient(NAME, peer = PEER)
            val configuration = configurationOf(configured) { tls = credentials }
            configuration.resilience.maxAttempts shouldBe 2
            configuration.resilience.retryWindow shouldBe 20.seconds
            configuration.resilience.minRetriesPerSecond shouldBe FEW_RETRIES
            configuration.resilience.throttleWindow shouldBe 30.seconds
            val own = configuration.resilienceOf(PEER)
            own.retryRatio shouldBe SMALL_RATIO
            own.throttleMultiplier shouldBe LARGE_MULTIPLIER
            own.maxAttempts shouldBe ResilienceBuilder.DEFAULT_MAX_ATTEMPTS
            configuration.resilienceOf("other") shouldBe configuration.resilience
        }

        test("refuses a resilience out of its bounds at the place it is written") {
            val text = yamlOf(
                "resilience: {maxAttempts: 0}",
                TARGETS_LINE,
                "  $PEER: {hosts: [$HOST], resilience: {retryRatio: 2.0}}",
            )
            val rejected = ClientsSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
        }
    }

    context("the locality in the section clients") {
        test("sets the locality of one target in place of the one of the clients and refuses it out of bounds") {
            val text = yamlOf(
                TARGETS_LINE,
                "  $PEER: {hosts: [$HOST], locality: {isCrossRegion: true}}",
            )
            val model = ClientsSection.definition.valueOf(text)
            val pki = TestPki.create()
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            val credentials = pki.meshClient(NAME, peer = PEER)
            val configuration = configurationOf(configured) { tls = credentials }
            configuration.localityOf(PEER).isCrossRegion shouldBe true
            configuration.localityOf("other") shouldBe configuration.locality
            model.targets.getValue(PEER).toString() shouldContain "locality=ClientsLocality("
            val wrong = yamlOf(TARGETS_LINE, "  $PEER: {hosts: [$HOST], locality: {panicThreshold: 2.0}}")
            val refused = ClientsSection.definition.resolutionOf(wrong).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = refused.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.OUT_OF_RANGE)
        }

        test("sets how the calls prefer their own zone, cell and region and refuses values out of bounds") {
            val text = yamlOf(
                "locality:",
                "  mode: Off",
                "  overprovisioning: 1.2",
                "  panicThreshold: 0.3",
                "  minZoneEndpoints: 3",
                "  isCrossRegion: true",
            )
            val model = ClientsSection.definition.valueOf(text)
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            val locality = configurationOf(configured).locality
            locality.mode shouldBe LocalityMode.Off
            locality.overprovisioning shouldBe OVERPROVISIONED
            locality.panicThreshold shouldBe PANIC
            locality.minZoneEndpoints shouldBe ZONE_ENDPOINTS
            locality.isCrossRegion shouldBe true
            model.locality shouldBe ClientsLocality(
                mode = LocalityMode.Off,
                overprovisioning = OVERPROVISIONED,
                panicThreshold = PANIC,
                minZoneEndpoints = ZONE_ENDPOINTS,
                isCrossRegion = true,
            )
            ClientsLocality().toString() shouldBe
                "ClientsLocality(mode=default, overprovisioning=default, panicThreshold=default, " +
                "minZoneEndpoints=default, isCrossRegion=default)"
            (ClientsLocality() == Any()) shouldBe false
            val refused = ClientsSection.definition.resolutionOf(yamlOf("locality: {overprovisioning: 9.0}"))
            val rejected = refused.shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.OUT_OF_RANGE)
        }
    }

    context("the section clients") {
        test("calls every target of the text on the mesh and over IPC with the key material of the text") {
            val pki = TestPki.create()
            val text = yamlOf(
                TLS_LINE,
                DOMAINS_LINE,
                "balancing: RoundRobin",
                "preferIpc: false",
                "ejectionFailures: $FAILURES",
                "ejection: 30s",
                "timeouts: {connect: 2s, answer: 5s}",
                TARGETS_LINE,
                "  $PEER: {hosts: [$HOST], port: $PORT, ipc: $PEER, ipcScope: System}",
            )
            val model = ClientsSection.definition.valueOf(text)
            val prepared = ClientsSection.prepare(model, materialsOf(pki).materials())
            val configuration = configurationOf(prepared.configured())
            configuration.balancing shouldBe Balancing.RoundRobin
            configuration.isIpcPreferred shouldBe false
            configuration.ejectionFailures shouldBe FAILURES
            configuration.ejection shouldBe 30.seconds
            configuration.timeouts shouldBe Timeouts(connect = 2.seconds, answer = 5.seconds)
            checkNotNull(configuration.tls).configuration.identities.size shouldBe 1
            val endpoints = configuration.targets.getValue(PEER).endpoints
            val mesh = endpoints.first().shouldBeInstanceOf<Endpoint.Mesh>()
            mesh.host shouldBe HOST
            mesh.port.value shouldBe PORT
            val local = endpoints.last().shouldBeInstanceOf<Endpoint.Ipc>()
            val ipc = local.address.shouldBeInstanceOf<IpcAddress.Named>()
            ipc.scope shouldBe IpcScope.System
        }

        test("leaves the context of the mesh to the code when the text names no key material") {
            val pki = TestPki.create()
            val credentials = pki.meshClient(NAME, peer = PEER)
            val model = ClientsSection.definition.valueOf(yamlOf(TARGETS_LINE, "  $PEER: {hosts: [$HOST]}"))
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            val configuration = configurationOf(configured) { tls = credentials }
            configuration.tls shouldBe credentials
            configuration.balancing shouldBe Balancing.PowerOfTwo
        }

        test("reports missing key material at the place of the material") {
            val model = ClientsSection.definition.valueOf(yamlOf(TLS_LINE, DOMAINS_LINE))
            val failure = ClientsSection.prepare(model, MemoryMaterials().materials())
            val problems = failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems
            problems.map(SectionProblem::at) shouldBe listOf("/tls/identity", "/tls/anchors")
        }

        test("reaches every host of a target") {
            val document = yamlOf(TARGETS_LINE, "  $PEER: {hosts: [first, 'second:19443']}")
            val model = ClientsSection.definition.valueOf(document)
            val configured = ClientsSection.prepare(model, MemoryMaterials().materials()).configured()
            val credentials = TestPki.create().meshClient(NAME, peer = PEER)
            val endpoints = configurationOf(configured) { tls = credentials }.targets.getValue(PEER).endpoints
            endpoints.map(Endpoint::toString) shouldBe listOf("Mesh(first:9443)", "Mesh(second:19443)")
            val many = List(65) { index -> "host-$index" }
            val refused = ClientsSection.definition.resolutionOf(yamlOf(TARGETS_LINE, "  $PEER: {hosts: $many}"))
            val errors = refused.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.filter { found -> found.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.INVALID_ADDRESS)
        }

        test("refuses key material without trust domains, bad trust domains and bad targets") {
            val text = yamlOf(TLS_LINE, TARGETS_LINE, "  $PEER: {hosts: [''], port: 0, ipc: Bad Name}")
            val rejected = ClientsSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING_TRUST_DOMAIN,
                ViolationCodes.INVALID_ADDRESS,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.INVALID_IPC_NAME,
            )
            val untrusted = ClientsSection.definition.resolutionOf(yamlOf("tls: {}", "trustDomains: [Bad Domain]"))
            val diagnostics = untrusted.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            diagnostics.filter { found -> found.isError }.map { found -> found.code } shouldBe
                listOf(ViolationCodes.INVALID_TRUST_DOMAIN)
        }

        test("refuses trust domains without key material, because the context of the code decides whom it trusts") {
            val rejected = ClientsSection.definition.resolutionOf(DOMAINS_LINE)
            val diagnostics = rejected.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            diagnostics.filter { found -> found.isError }.map { found -> found.code } shouldBe
                listOf(ViolationCodes.WITHOUT_EFFECT)
        }
    }

    context("the model of the section") {
        test("reads and writes every field and shows it") {
            val retrying = ClientsResilience(
                maxAttempts = 2,
                retryRatio = 0.2,
                minRetriesPerSecond = 3.0,
                retryWindow = 20.seconds,
                throttleMultiplier = 1.5,
                throttleWindow = 30.seconds,
            )
            val target = ClientsTarget(
                hostNames = listOf(HOST),
                port = PORT,
                ipc = PEER,
                ipcScope = IpcScope.System,
                resilience = retrying,
                identity = NAME,
            )
            val identity = IdentityMaterial(certificates = CHAIN)
            val material = TlsMaterial(identity = identity, anchorNames = listOf(ANCHOR))
            val model = ClientsModel(
                tls = material,
                trustDomainNames = listOf(TestPki.TRUST_DOMAIN),
                balancing = Balancing.RoundRobin,
                isIpcPreferred = false,
                ejectionFailures = FAILURES,
                ejection = 30.seconds,
                timeouts = ClientsTimeouts(connect = 2.seconds, answer = 5.seconds),
                targetsByService = mapOf(PEER to target),
                resilience = retrying,
            )
            checkRoundTrips(ClientsResilience.serializer(), empty = ClientsResilience(), full = retrying)
            checkRoundTrips(ClientsTarget.serializer(), empty = ClientsTarget(), full = target)
            checkRoundTrips(ClientsModel.serializer(), empty = ClientsModel(), full = model)
            model.targets shouldBe mapOf(PEER to target)
            listOf(retrying, target, model).forEach { value ->
                value shouldNotBe NAME
                value.hashCode() shouldBe value.hashCode()
            }
            target.toString() shouldContain
                """ClientsTarget(hosts=["$HOST"], port=$PORT, ipc="$PEER", ipcScope=System, """
            ClientsTarget().toString() shouldContain "ClientsTarget(hosts=[], port=9443, ipc=none, ipcScope=User, "
            ClientsTarget().toString() shouldContain "resilience=default, locality=default, identity=own)"
            retrying.toString() shouldContain "maxAttempts=2"
            ClientsResilience().toString() shouldContain "maxAttempts=default"
            model.toString() shouldContain "resilience=ClientsResilience("
            model.toString() shouldContain "balancing=RoundRobin"
            model.toString() shouldContain "locality=default"
            ClientsModel(locality = ClientsLocality(mode = LocalityMode.Off)).toString() shouldContain
                "locality=ClientsLocality(mode=Off, "
            ClientsModel().toString() shouldContain "tls=none"
        }
    }
})
