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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val READER: String = "reader"

class AccessIndexTest : FunSpec({
    context("the access index of the benchmarks") {
        test("allows what a binding of a subject names and nothing else") {
            val index = AccessIndex(
                roles = listOf(roleOf(READER, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST)),
                bindings = listOf(bindingOf(name = READER, role = READER, subject = ORDERS_ID)),
            )
            index.allows(ORDERS_ID, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe true
            index.allows(PAYMENTS_ID, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe false
        }
    }
})
