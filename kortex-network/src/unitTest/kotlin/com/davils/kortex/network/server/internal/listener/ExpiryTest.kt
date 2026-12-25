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

package com.davils.kortex.network.server.internal.listener

import com.davils.kapi.runtime.server.PeerAttributes
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.x509.Certificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.awaitCancellation
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val ANSWERED: String = "/answered"
private const val WAITING: String = "/waiting"

private suspend fun statusAt(now: Instant, path: String, certificate: Certificate?): HttpStatusCode {
    var status = HttpStatusCode.Processing
    testApplication {
        application {
            intercept(ApplicationCallPipeline.Setup) {
                certificate?.let { found -> call.attributes.put(PeerAttributes.certificates, listOf(found)) }
            }
            expire(object : Clock {
                override fun now(): Instant = now
            })
            routing {
                get(ANSWERED) { call.respondText("answered") }
                get(WAITING) { awaitCancellation() }
            }
        }
        status = client.get(path).status
    }
    return status
}

class ExpiryTest : FunSpec({
    context("a call over a connection with a client certificate") {
        test("is served while the certificate is valid and refused with 401 before and after") {
            val certificate = TestPki.create().svid("orders").certificate
            val early = certificate.notBefore - 1.seconds
            val late = certificate.notAfter - 1.seconds
            statusAt(now = early, path = ANSWERED, certificate = certificate) shouldBe HttpStatusCode.Unauthorized
            statusAt(now = certificate.notBefore, path = ANSWERED, certificate = certificate) shouldBe HttpStatusCode.OK
            statusAt(now = late, path = ANSWERED, certificate = certificate) shouldBe HttpStatusCode.OK
            statusAt(now = certificate.notAfter, path = ANSWERED, certificate = certificate) shouldBe
                HttpStatusCode.Unauthorized
        }

        test("ends when the certificate expires while it runs") {
            val certificate = TestPki.create().svid("orders").certificate
            val soon = certificate.notAfter - 50.milliseconds
            statusAt(now = soon, path = WAITING, certificate = certificate) shouldBe HttpStatusCode.Unauthorized
        }

        test("is served without a certificate") {
            statusAt(now = Instant.DISTANT_PAST, path = ANSWERED, certificate = null) shouldBe HttpStatusCode.OK
        }
    }
})
