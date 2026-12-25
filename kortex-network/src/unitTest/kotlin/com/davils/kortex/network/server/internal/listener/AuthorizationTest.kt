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
import com.davils.kapi.runtime.server.request.PeerIdentity
import com.davils.kortex.network.server.MeshAuthorizer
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

private const val USER: String = "orders"

private suspend fun statusFor(user: String?, vararg authorizers: MeshAuthorizer): HttpStatusCode {
    var status = HttpStatusCode.Processing
    testApplication {
        application {
            intercept(ApplicationCallPipeline.Setup) {
                user?.let { found -> call.attributes.put(PeerAttributes.identity, PeerIdentity(user = found)) }
            }
            authorize(authorizers.toList())
            routing { get("/") { call.respondText("served") } }
        }
        status = client.get("/").status
    }
    return status
}

class AuthorizationTest : FunSpec({
    context("a call to a listener whose callers are authorized") {
        test("is refused when nothing identifies its caller, even if every authorizer would let it through") {
            statusFor(user = null) shouldBe HttpStatusCode.Forbidden
            statusFor(user = null, MeshAuthorizer { true }) shouldBe HttpStatusCode.Forbidden
        }

        test("is served only when every authorizer allows its caller, and a failing one denies") {
            statusFor(user = USER) shouldBe HttpStatusCode.OK
            statusFor(user = USER, MeshAuthorizer { true }) shouldBe HttpStatusCode.OK
            statusFor(user = USER, MeshAuthorizer { true }, MeshAuthorizer { false }) shouldBe HttpStatusCode.Forbidden
            statusFor(user = USER, MeshAuthorizer { error("unreachable") }) shouldBe HttpStatusCode.Forbidden
        }
    }
})
