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
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.server.MeshAuthorizer
import com.davils.kortex.network.server.OperationGuard
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.withLock

private const val SERVICE_SEGMENT: String = "service"

internal fun serviceOf(id: SpiffeId, trustDomain: TrustDomain): String? {
    val segments = id.segments.takeIf { found -> id.memberOf(trustDomain) && found.size == 2 }
    return segments?.takeIf { found -> found.first() == SERVICE_SEGMENT }?.last()
}

internal class Access(
    private val service: String,
    private val trustDomain: TrustDomain,
) : MeshAuthorizer, OperationGuard {
    private val lock: ReentrantLock = ReentrantLock()
    private val permitted: AtomicReference<Set<AccessSource>> = AtomicReference(emptySet())
    private val scoped: AtomicReference<Map<AccessSource, Set<String>>> = AtomicReference(emptyMap())
    private val cells: AtomicReference<Map<TrustDomain, String>> = AtomicReference(emptyMap())
    private val regions: AtomicReference<Map<String, Set<String>>> = AtomicReference(emptyMap())
    private val held: AtomicReference<Map<String, ControlPlaneAccessPolicy>> = AtomicReference(emptyMap())

    fun update(policies: Map<String, ControlPlaneAccessPolicy>) {
        lock.withLock {
            held.store(policies)
            granted(policies)
        }
    }

    private fun granted(policies: Map<String, ControlPlaneAccessPolicy>) {
        val mine = policies.values.filter { policy -> policy.target == service }
        val scopes = mine.map { policy -> policy to policy.operations.orEmpty() }
        val (narrow, wide) = scopes.partition { (_, operations) -> operations.isNotEmpty() }
        permitted.store(wide.flatMap { (policy, _) -> sourcesOf(policy) }.toSet())
        val pairs = narrow.flatMap { (policy, operations) -> sourcesOf(policy).map { source -> source to operations } }
        val grouped = pairs.groupBy(keySelector = { pair -> pair.first }, valueTransform = { pair -> pair.second })
        scoped.store(grouped.mapValues { (_, lists) -> lists.flatten().toSet() })
    }

    fun federate(domains: Map<TrustDomain, String>, regions: Map<String, Set<String>> = emptyMap()) {
        lock.withLock {
            cells.store(domains)
            this.regions.store(regions)
            granted(held.load())
        }
    }

    override suspend fun allows(caller: Principal): Boolean {
        val peer = peerOf(caller) ?: return false
        return isWhole(peer) || peer in scoped.load()
    }

    override suspend fun allows(operation: String?, caller: Principal?): Boolean {
        val peer = caller?.let(::peerOf) ?: return false
        val isNamed = operation != null && operation in scoped.load()[peer].orEmpty()
        return isNamed || isWhole(peer)
    }

    private fun sourcesOf(policy: ControlPlaneAccessPolicy): List<AccessSource> {
        val known = regions.load()
        val regional = policy.regions.orEmpty().flatMap { region -> known[region].orEmpty() }
        val reach = (listOf<String?>(null) + policy.cells.orEmpty() + regional).distinct()
        return policy.sources.flatMap { source -> reach.map { cell -> AccessSource(cell = cell, service = source) } }
    }

    private fun isWhole(peer: AccessSource): Boolean =
        peer == AccessSource(cell = null, service = service) || peer in permitted.load()

    private fun peerOf(caller: Principal): AccessSource? {
        val id = SpiffeId.parse(caller.id).getOrNull() ?: return null
        val isOwn = id.memberOf(trustDomain)
        val cell = cells.load()[id.trustDomain].takeUnless { isOwn }
        val isKnown = isOwn || cell != null
        val service = serviceOf(id, id.trustDomain).takeIf { isKnown }
        return service?.let { name -> AccessSource(cell = cell, service = name) }
    }
}
