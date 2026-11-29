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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.Principal
import com.davils.kortex.controlplane.api.model.ControlPlaneAccessPolicy
import com.davils.kortex.server.MeshAuthorizer
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val SERVICE_SEGMENT: String = "service"

internal fun serviceOf(id: SpiffeId, trustDomain: TrustDomain): String? {
    val segments = id.segments.takeIf { found -> id.memberOf(trustDomain) && found.size == 2 }
    return segments?.takeIf { found -> found.first() == SERVICE_SEGMENT }?.last()
}

internal class Access(private val service: String, private val trustDomain: TrustDomain) : MeshAuthorizer {
    private val permitted: AtomicReference<Set<String>> = AtomicReference(emptySet())

    fun update(policies: Map<String, ControlPlaneAccessPolicy>) {
        val granting = policies.values.filter { policy ->
            policy.target == service && policy.operations.isNullOrEmpty()
        }
        val sources = granting.flatMap { policy -> policy.sources }
        permitted.store(sources.toSet())
    }

    override suspend fun allows(caller: Principal): Boolean {
        val id = SpiffeId.parse(caller.id).getOrNull()
        val peer = id?.let { found -> serviceOf(found, trustDomain) }
        return peer != null && (peer == service || peer in permitted.load())
    }
}
