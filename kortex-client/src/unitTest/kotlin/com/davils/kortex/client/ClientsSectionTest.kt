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

package com.davils.kortex.client

import com.davils.knot.configuration.core.resolve.Resolution
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.configuration.Configured
import com.davils.kortex.configuration.IdentityMaterial
import com.davils.kortex.configuration.SectionFailure
import com.davils.kortex.configuration.SectionProblem
import com.davils.kortex.configuration.TlsMaterial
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
                TARGETS_LINE,
                "  $PEER: {host: $HOST, port: $PORT, ipc: $PEER, ipcScope: System}",
            )
            val model = ClientsSection.definition.valueOf(text)
            val prepared = ClientsSection.prepare(model, materialsOf(pki).materials())
            val configuration = configurationOf(prepared.configured())
            configuration.balancing shouldBe Balancing.RoundRobin
            configuration.isIpcPreferred shouldBe false
            configuration.ejectionFailures shouldBe FAILURES
            configuration.ejection shouldBe 30.seconds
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
            val model = ClientsSection.definition.valueOf(yamlOf(TARGETS_LINE, "  $PEER: {host: $HOST}"))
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

        test("refuses key material without trust domains, bad trust domains and bad targets") {
            val text = yamlOf(TLS_LINE, TARGETS_LINE, "  $PEER: {host: '', port: 0, ipc: Bad Name}")
            val rejected = ClientsSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING_TRUST_DOMAIN,
                ViolationCodes.INVALID_ADDRESS,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.INVALID_IPC_NAME,
            )
            val untrusted = ClientsSection.definition.resolutionOf("trustDomains: [Bad Domain]")
            val diagnostics = untrusted.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            diagnostics.filter { found -> found.isError }.map { found -> found.code } shouldBe
                listOf(ViolationCodes.INVALID_TRUST_DOMAIN)
        }
    }

    context("the model of the section") {
        test("reads and writes every field and shows it") {
            val target = ClientsTarget(host = HOST, port = PORT, ipc = PEER, ipcScope = IpcScope.System)
            val identity = IdentityMaterial(certificates = CHAIN)
            val material = TlsMaterial(identity = identity, anchorNames = listOf(ANCHOR))
            val model = ClientsModel(
                tls = material,
                trustDomainNames = listOf(TestPki.TRUST_DOMAIN),
                balancing = Balancing.RoundRobin,
                isIpcPreferred = false,
                ejectionFailures = FAILURES,
                ejection = 30.seconds,
                targetsByService = mapOf(PEER to target),
            )
            checkRoundTrips(ClientsTarget.serializer(), empty = ClientsTarget(), full = target)
            checkRoundTrips(ClientsModel.serializer(), empty = ClientsModel(), full = model)
            model.targets shouldBe mapOf(PEER to target)
            listOf(target, model).forEach { value ->
                value shouldNotBe NAME
                value.hashCode() shouldBe value.hashCode()
            }
            target.toString() shouldBe """ClientsTarget(host="$HOST", port=$PORT, ipc="$PEER", ipcScope=System)"""
            ClientsTarget().toString() shouldBe "ClientsTarget(host=none, port=9443, ipc=none, ipcScope=User)"
            model.toString() shouldContain "balancing=RoundRobin"
            ClientsModel().toString() shouldContain "tls=none"
        }
    }
})
