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

package com.davils.kortex.controlplane.internal.access

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.cache.Snapshot
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private val readable: Set<ControlPlaneKind> =
    setOf(
        ControlPlaneKind.ENDPOINTSLICES,
        ControlPlaneKind.ACCESSPOLICIES,
        ControlPlaneKind.TRUSTBUNDLES,
    )
private val owned: Set<ControlPlaneKind> = setOf(ControlPlaneKind.CONFIGS, ControlPlaneKind.FLAGS)
private val reads: Set<ControlPlaneVerb> = setOf(ControlPlaneVerb.GET, ControlPlaneVerb.LIST, ControlPlaneVerb.WATCH)

internal class Authorizer(
    private val trustDomain: TrustDomain,
    private val admins: Set<String>,
    private val roles: Resources<ControlPlaneRole>,
    private val bindings: Resources<ControlPlaneRoleBinding>,
    private val roleCache: Cache<ControlPlaneRole>,
    private val bindingCache: Cache<ControlPlaneRoleBinding>,
) {
    private val indexed: AtomicReference<Grants?> = AtomicReference(null)

    fun callerOf(principal: String?): Caller? {
        val id = principal?.let { text -> SpiffeId.parse(text).getOrNull() }
        return id?.takeIf { found -> found.memberOf(trustDomain) }?.let(::Caller)
    }

    suspend fun accessOf(
        caller: Caller?,
        kind: ControlPlaneKind,
        verb: ControlPlaneVerb,
    ): Outcome<Access, ControlPlaneFailure> {
        val refusal = refusalOf(caller, kind, verb)
        val isOwn = refusal == ControlPlaneFailure.Denied && kind in owned && verb in reads
        val own = caller?.service?.takeIf { isOwn }
        val access = caller?.takeIf { refusal == null || own != null }?.let { known -> Access(known, scope = own) }
        return access?.let { found -> Outcome.Success(found) }
            ?: Outcome.Failure(refusal ?: ControlPlaneFailure.Denied)
    }

    suspend fun isStanding(access: Access, kind: ControlPlaneKind, verb: ControlPlaneVerb): Boolean {
        val isKnown = roleCache.isSynced && bindingCache.isSynced
        val current = access.takeUnless { isKnown } ?: accessOf(access.caller, kind, verb).getOrNull()
        return current != null && current.scope == access.scope
    }

    suspend fun refusalOf(caller: Caller?, kind: ControlPlaneKind, verb: ControlPlaneVerb): ControlPlaneFailure? {
        val isBuiltIn = kind in readable && verb in reads
        val isAllowed = caller != null && (isBuiltIn || caller.id.text in admins)
        if (isAllowed) return null
        val grants = caller?.let { _ -> grants() }
        val isBound = caller != null && grants?.getOrNull()?.allows(caller.id.text, kind, verb) == true
        return (grants?.failureOrNull() ?: ControlPlaneFailure.Denied).takeUnless { isBound }
    }

    private suspend fun grants(): Outcome<Grants, ControlPlaneFailure> {
        val roleSnapshot = roleCache.snapshot
        val bindingSnapshot = bindingCache.snapshot
        val isCached = roleSnapshot.isSynced && bindingSnapshot.isSynced
        if (isCached) return Outcome.Success(grantsOf(roleSnapshot, bindingSnapshot))
        return itemsOf(roleCache, roles).flatMap { roleItems ->
            itemsOf(bindingCache, bindings).map { bindingItems ->
                Grants.of(roles = roleItems, bindings = bindingItems, roleRevision = -1L, bindingRevision = -1L)
            }
        }
    }

    private fun grantsOf(
        roleSnapshot: Snapshot<ControlPlaneRole>,
        bindingSnapshot: Snapshot<ControlPlaneRoleBinding>,
    ): Grants {
        val current = indexed.load()
        val isCurrent =
            current?.roleRevision == roleSnapshot.revision && current.bindingRevision == bindingSnapshot.revision
        val built = current.takeIf { isCurrent } ?: Grants.of(
            roles = roleSnapshot.items.values,
            bindings = bindingSnapshot.items.values,
            roleRevision = roleSnapshot.revision,
            bindingRevision = bindingSnapshot.revision,
        )
        indexed.store(built)
        return built
    }

    private suspend fun <T> itemsOf(
        cache: Cache<T>,
        resources: Resources<T>,
    ): Outcome<Collection<T>, ControlPlaneFailure> {
        val snapshot = cache.snapshot
        if (snapshot.isSynced) return Outcome.Success(snapshot.items.values)
        return resources.list().map { listed -> listed.items }
    }
}
