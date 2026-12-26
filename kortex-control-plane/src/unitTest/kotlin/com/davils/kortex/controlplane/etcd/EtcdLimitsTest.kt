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

package com.davils.kortex.controlplane.etcd

import com.davils.konfig.core.resolve.Resolution
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.yamlOf
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val MEMBERS: String = "endpoints: ['https://etcd-0.internal:2379']"
private const val IDENTITY: String = "identity: {certificates: etcd/client.pem, key: etcd/client.key}"
private const val TLS: String = "tls: {$IDENTITY, anchors: [etcd/ca.pem]}"

private suspend fun errorsOf(text: String): List<Any?> {
    val refused = EtcdSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
    return refused.diagnostics.filter { diagnostic -> diagnostic.isError }.map { diagnostic -> diagnostic.code }
}

class EtcdLimitsTest : FunSpec({
    context("the check of the section etcd") {
        test("refuses plaintext members, missing identities and unverified host names, which the start refuses") {
            errorsOf(yamlOf("endpoints: ['http://etcd-0.internal:2379']", TLS)) shouldBe
                listOf(ViolationCodes.INVALID_ENDPOINT)
            errorsOf(yamlOf(MEMBERS, "tls: {anchors: [etcd/ca.pem]}")) shouldBe listOf(ViolationCodes.TLS_MISMATCH)
            val unverified = "tls: {$IDENTITY, anchors: [etcd/ca.pem], verifyHostnames: false}"
            errorsOf(yamlOf(MEMBERS, unverified)) shouldBe listOf(ViolationCodes.TLS_MISMATCH)
        }

        test("writes every timeout as it reads it") {
            val full = EtcdTimeouts(connect = 1.seconds, call = 2.seconds, attempt = 3.seconds, streamProbe = 4.seconds)
            checkRoundTrips(EtcdTimeouts.serializer(), empty = EtcdTimeouts(), full = full)
        }

        test("refuses every timeout that is not positive and finite") {
            listOf("connect", "call", "attempt", "streamProbe").forEach { name ->
                listOf("0s", "-1s", "Infinity").forEach { value ->
                    withClue("$name: $value") {
                        errorsOf(yamlOf(MEMBERS, TLS, "timeouts: {$name: $value}")) shouldBe
                            listOf(ViolationCodes.INVALID_TIMEOUT)
                    }
                }
            }
        }
    }
})
