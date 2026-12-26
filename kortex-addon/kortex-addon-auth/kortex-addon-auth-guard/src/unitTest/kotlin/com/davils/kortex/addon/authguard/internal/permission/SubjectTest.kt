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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.kortex.addon.authguard.fixture.Policies
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PEER: String = "spiffe://example.org/orders"

private fun keyOf(id: String, isUser: Boolean): String = Subject.of(tenant = "acme", id = id, isUser = isUser).key

class SubjectTest : FunSpec({
    context("whoever calls") {
        test("is a user, a service of the mesh or an app, and none of them passes as another") {
            keyOf(id = "ada", isUser = true) shouldBe "acme user:ada"
            keyOf(id = PEER, isUser = true) shouldBe "acme user:$PEER"
            keyOf(id = PEER, isUser = false) shouldBe "acme service:$PEER"
            keyOf(id = "shop", isUser = false) shouldBe "acme client:shop"
        }

        test("does not leave what it asks for in a text") {
            "${Policies.account(owner = "ada")}" shouldBe "Resource(${Policies.ACCOUNT})"
        }
    }
})
