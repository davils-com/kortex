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

package com.davils.kortex.server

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
import com.davils.kortex.fixture.pki.meshServer
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.tls.ClientAuthentication
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val CHAIN: String = "server/server.pem"
private const val KEY: String = "server/server.key"
private const val ANCHOR: String = "server/ca.pem"
private const val NAME: String = "orders"
private const val HOST: String = "127.0.0.1"
private const val PUBLIC_PORT: Int = 18_443
private const val MESH_PORT: Int = 19_443
private const val BOOTSTRAP_PORT: Int = 19_444
private const val CONNECTIONS: Int = 8
private const val IDENTITY_LINES: String = "{identity: {certificates: $CHAIN, key: $KEY}, anchors: [$ANCHOR]}"
private const val MESH_LINE: String = "mesh: {port: $MESH_PORT}"

private suspend fun materialsOf(pki: TestPki): MemoryMaterials {
    val source = MemoryMaterials()
    source.identity(certificates = CHAIN, key = KEY, identity = pki.svid(NAME))
    source.anchor(name = ANCHOR, anchor = pki.anchor)
    return source
}

private fun Outcome<Configured<ServerBuilder>, SectionFailure>.configured(): Configured<ServerBuilder> =
    shouldBeInstanceOf<Outcome.Success<Configured<ServerBuilder>>>().value

private fun configurationOf(configured: Configured<ServerBuilder>): ServerConfiguration {
    val builder = ServerBuilder()
    configured.applyTo(builder)
    return builder.build()
}

class ServerSectionTest : FunSpec({
    context("the section server") {
        test("declares every listener of the text with its key material") {
            val pki = TestPki.create()
            val text = yamlOf(
                "http: {host: $HOST, port: $PUBLIC_PORT, tls: $IDENTITY_LINES, handshakeTimeout: 5s}",
                "mesh: {port: $MESH_PORT, tls: $IDENTITY_LINES, trustDomains: [${TestPki.TRUST_DOMAIN}]}",
                "ipc: {name: $NAME, scope: System, maxConnections: $CONNECTIONS}",
                "bootstrap: {port: $BOOTSTRAP_PORT, tls: $IDENTITY_LINES}",
                "drainTimeout: 20s",
            )
            val model = ServerSection.definition.valueOf(text)
            val configuration = configurationOf(ServerSection.prepare(model, materialsOf(pki).materials()).configured())
            configuration.drainTimeout shouldBe 20.seconds
            ServerSection.isPlaintext(model) shouldBe false
            val http = checkNotNull(configuration.http)
            http.host shouldBe HOST
            http.port.value shouldBe PUBLIC_PORT
            http.handshakeTimeout shouldBe 5.seconds
            checkNotNull(http.tls).configuration.applicationProtocols shouldBe listOf("h2", "http/1.1")
            val mesh = checkNotNull(configuration.mesh)
            mesh.port.value shouldBe MESH_PORT
            mesh.context.configuration.clientAuthentication shouldBe ClientAuthentication.Required
            val listener = checkNotNull(configuration.ipc)
            listener.maxConnections shouldBe CONNECTIONS
            val ipc = listener.listenAddress.shouldBeInstanceOf<IpcAddress.Named>()
            ipc.name.value shouldBe NAME
            ipc.scope shouldBe IpcScope.System
            checkNotNull(configuration.bootstrap).port.value shouldBe BOOTSTRAP_PORT
        }

        test("takes the context of the code for a mesh listener without key material and binds no other listener") {
            val pki = TestPki.create()
            val credentials = pki.meshServer(NAME)
            val model = ServerSection.definition.valueOf(MESH_LINE)
            val configured = serverSection(meshTls = credentials).prepare(model, MemoryMaterials().materials())
            val configuration = configurationOf(configured.configured())
            checkNotNull(configuration.mesh).context shouldBe credentials
            configuration.http shouldBe null
            configuration.ipc shouldBe null
            configuration.bootstrap shouldBe null
        }

        test("serves plain HTTP only when the text asks for it and loads no key material then") {
            val model = ServerSection.definition.valueOf("http: {port: $PUBLIC_PORT, plaintext: true}")
            val prepared = ServerSection.prepare(model, MemoryMaterials().materials())
            val configuration = configurationOf(prepared.configured())
            val http = checkNotNull(configuration.http)
            http.isTlsDisabled shouldBe true
            http.tls shouldBe null
            ServerSection.isPlaintext(model) shouldBe true
            ServerSection.isPlaintext(ServerSection.definition.valueOf(MESH_LINE)) shouldBe false
        }

        test("reports the missing key material of every listener at once") {
            val text = yamlOf(
                "http: {tls: $IDENTITY_LINES}",
                "mesh: {tls: $IDENTITY_LINES, trustDomains: [${TestPki.TRUST_DOMAIN}]}",
                "bootstrap: {tls: $IDENTITY_LINES}",
            )
            val model = ServerSection.definition.valueOf(text)
            val failure = ServerSection.prepare(model, MemoryMaterials().materials())
            val problems = failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems
            problems.map(SectionProblem::at).toSet() shouldBe setOf(
                "/http/tls/identity",
                "/http/tls/anchors",
                "/mesh/tls/identity",
                "/mesh/tls/anchors",
                "/bootstrap/tls/identity",
                "/bootstrap/tls/anchors",
            )
            problems.first().shouldBeInstanceOf<SectionProblem.Material>().failure shouldBe MaterialFailure.Missing
        }

        test("refuses listeners without an address or a port, a mesh without trust domains and a bad IPC name") {
            val text = yamlOf(
                "http: {host: '', port: 0}",
                "mesh: {port: 70000, tls: {}}",
                "ipc: {name: Bad Name}",
                "bootstrap: {host: '', port: 0}",
            )
            val rejected = ServerSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_ADDRESS,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.MISSING_TRUST_DOMAIN,
                ViolationCodes.INVALID_IPC_NAME,
                ViolationCodes.INVALID_ADDRESS,
                ViolationCodes.INVALID_PORT,
            )
            val untrusted = ServerSection.definition.resolutionOf("mesh: {trustDomains: [Bad Domain]}")
            val diagnostics = untrusted.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            val refused = diagnostics.filter { found -> found.isError }
            refused.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.INVALID_TRUST_DOMAIN)
        }
    }

    context("the model of the section") {
        test("reads and writes every listener and shows it") {
            val identity = IdentityMaterial(certificates = CHAIN)
            val material = TlsMaterial(identity = identity, anchorNames = listOf(ANCHOR))
            val http = ServerHttp(
                host = HOST,
                port = PUBLIC_PORT,
                tls = material,
                isPlaintext = true,
                handshakeTimeout = 5.seconds,
            )
            val mesh = ServerMesh(
                host = HOST,
                port = MESH_PORT,
                tls = material,
                trustDomainNames = listOf(TestPki.TRUST_DOMAIN),
                handshakeTimeout = 5.seconds,
            )
            val ipc = ServerIpc(name = NAME, scope = IpcScope.System, maxConnections = CONNECTIONS)
            val bootstrap = ServerBootstrap(
                host = HOST,
                port = BOOTSTRAP_PORT,
                tls = material,
                handshakeTimeout = 5.seconds,
            )
            val model = ServerModel(
                http = http,
                mesh = mesh,
                ipc = ipc,
                bootstrap = bootstrap,
                drainTimeout = 20.seconds,
            )
            checkRoundTrips(ServerHttp.serializer(), empty = ServerHttp(), full = http)
            checkRoundTrips(ServerMesh.serializer(), empty = ServerMesh(), full = mesh)
            checkRoundTrips(ServerIpc.serializer(), empty = ServerIpc(), full = ipc)
            checkRoundTrips(ServerBootstrap.serializer(), empty = ServerBootstrap(), full = bootstrap)
            checkRoundTrips(ServerModel.serializer(), empty = ServerModel(), full = model)
            listOf(http, mesh, ipc, bootstrap, model).forEach { value ->
                value shouldNotBe NAME
                value.hashCode() shouldBe value.hashCode()
            }
            model.toString() shouldContain "ipc=ServerIpc(name=\"$NAME\", scope=System, maxConnections=$CONNECTIONS)"
            ServerModel().toString() shouldBe
                "ServerModel(http=none, mesh=none, ipc=none, bootstrap=none, drainTimeout=10s)"
            ServerMesh().toString() shouldContain "tls=code"
            mesh.toString() shouldContain TestPki.TRUST_DOMAIN
            http.toString() shouldContain "isPlaintext=true"
            bootstrap.toString() shouldContain "port=$BOOTSTRAP_PORT"
        }
    }
})
