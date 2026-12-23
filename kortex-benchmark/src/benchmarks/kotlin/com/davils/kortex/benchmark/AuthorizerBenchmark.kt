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

package com.davils.kortex.benchmark

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.AccessIndex
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.State

@State(Scope.Benchmark)
class AuthorizerBenchmark {
    private val index: AccessIndex = AccessIndex(
        roles = List(ROLES) { index ->
            ControlPlaneRole(
                metadata = ControlPlaneMetadata(name = "role-$index"),
                rules = listOf(
                    ControlPlaneRule(kinds = listOf(ControlPlaneKind.ROLES), verbs = listOf(ControlPlaneVerb.LIST)),
                ),
            )
        },
        bindings = List(BINDINGS) { index ->
            ControlPlaneRoleBinding(
                metadata = ControlPlaneMetadata(name = "binding-$index"),
                role = "role-${index % ROLES}",
                subjects = listOf("spiffe://kortex.test/service/service-$index"),
            )
        },
    )

    @Benchmark
    fun allowed(): Boolean = index.allows(SUBJECT, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST)

    @Benchmark
    fun denied(): Boolean = index.allows(SUBJECT, ControlPlaneKind.INSTANCES, ControlPlaneVerb.PUT)

    private companion object {
        private const val ROLES: Int = 200
        private const val BINDINGS: Int = 2_000
        private const val SUBJECT: String = "spiffe://kortex.test/service/service-1234"
    }
}
