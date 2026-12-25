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

package com.davils.kortex.network.server

import com.davils.konfig.core.resolve.Resolution
import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshServer
import com.davils.krypt.tls.TlsRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val NAME: String = "orders"
private const val PUBLIC_LINE: String = "http: {port: 18443, plaintext: true}"

private fun admissionsOutOfRange(): List<String> {
    val largest = mapOf(
        "initialLimit" to AdmissionBuilder.MAX_LIMIT,
        "minLimit" to AdmissionBuilder.MAX_LIMIT,
        "maxLimit" to AdmissionBuilder.MAX_LIMIT,
        "probes" to AdmissionBuilder.MAX_PROBES,
        "streams" to AdmissionBuilder.MAX_STREAMS,
    )
    val values = largest.flatMap { (name, most) -> listOf("$name: 0", "$name: ${most + 1}") }
    return values.map { value -> "ipc: {name: $NAME, admission: {$value}}" }
}

class ServerLimitsTest : FunSpec({
    context("the limits of the section server") {
        test("are the same for the check and for the start") {
            val pki = TestPki.create()
            val credentials = pki.meshServer(NAME)
            val joining = pki.context(TlsRole.Server, pki.svid(NAME))
            val limits = LimitCheck(
                section = ServerSection,
                serializer = ServerModel.serializer(),
                materials = MemoryMaterials().materials(),
                builder = {
                    ServerBuilder().apply {
                        meshTls = credentials
                        bootstrapTls = joining
                    }
                },
            )
            val accepted = listOf(
                "drainTimeout: 300s",
                "minimumDeadline: 0s",
                "minimumDeadline: 10s",
                "maxHandshakes: ${ServerBuilder.MIN_HANDSHAKES}",
                "headersTimeout: 300s",
                "bodyTimeout: 1h",
                "mesh: {port: 19443, handshakeTimeout: 60s}",
                "bootstrap: {port: 19444, handshakeTimeout: 60s}",
                "ipc: {name: $NAME, maxConnections: 4096}",
                "mesh: {port: 19443, admission: {maxLimit: 64}}",
            )
            accepted.forEach { line -> limits.accepts("$PUBLIC_LINE\n$line") }
            val refused = listOf(
                "drainTimeout: 0s",
                "drainTimeout: 301s",
                "minimumDeadline: -1ms",
                "minimumDeadline: 11s",
                "maxHandshakes: ${ServerBuilder.MIN_HANDSHAKES - 1}",
                "maxHandshakes: ${ServerBuilder.MAX_HANDSHAKES + 1}",
                "headersTimeout: 0s",
                "headersTimeout: 301s",
                "bodyTimeout: 0s",
                "bodyTimeout: 61m",
                "mesh: {port: 19443, handshakeTimeout: 0s}",
                "mesh: {port: 19443, handshakeTimeout: 61s}",
                "bootstrap: {port: 19444, handshakeTimeout: 61s}",
                "ipc: {name: $NAME, maxConnections: 0}",
                "ipc: {name: $NAME, maxConnections: 4097}",
                "ipc: {name: $NAME, admission: {initialLimit: 7}}",
                "mesh: {port: 19443, admission: {maxLimit: 63}}",
                "mesh: {port: 19443, admission: {minLimit: 65}}",
            )
            (refused + admissionsOutOfRange()).forEach { line -> limits.refuses("$PUBLIC_LINE\n$line") }
            limits.refuses("http: {port: 18443, plaintext: true, handshakeTimeout: 61s}")
        }

        test("allow no blank address and no port the system would choose, which only the code may ask for") {
            val listeners = listOf("http", "mesh", "bootstrap")
            val values = listOf("port: 0", "port: 65536", "host: ' '")
            val lines = listeners.flatMap { listener -> values.map { value -> "$listener: {$value}" } }
            lines.forEach { line ->
                ServerSection.definition.resolutionOf(line).shouldBeInstanceOf<Resolution.Rejected>()
            }
        }

        test("warn about a section without a listener, which only the code can declare then") {
            val resolved = ServerSection.definition.resolutionOf("drainTimeout: 5s")
            val diagnostics = resolved.shouldBeInstanceOf<Resolution.Resolved<ServerModel>>().diagnostics
            diagnostics.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.NO_LISTENER)
        }
    }
})
