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

import com.davils.kapi.runtime.server.security.Authorizer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AuthorizerContributionTest : FunSpec({
    context("the authorizer of a scheme") {
        test("serves every listener for callers unless it names some") {
            val contribution = AuthorizerContribution("user", Authorizer.DenyAll)
            contribution.exposures shouldBe setOf(Exposure.Public, Exposure.Mesh, Exposure.Ipc)
            contribution.toString() shouldBe "AuthorizerContribution(user, [Public, Mesh, Ipc])"
        }

        test("needs a scheme and a listener") {
            shouldThrow<IllegalArgumentException> { AuthorizerContribution(" ", Authorizer.DenyAll) }
            shouldThrow<IllegalArgumentException> { AuthorizerContribution("user", Authorizer.DenyAll, emptySet()) }
        }
    }

    context("the peer of a call") {
        test("is nobody outside of a call") { currentPeer() shouldBe null }
    }
})
