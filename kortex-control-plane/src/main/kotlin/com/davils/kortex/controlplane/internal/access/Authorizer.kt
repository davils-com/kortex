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

package com.davils.kortex.controlplane.internal.access

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.api.model.ControlPlaneKind
import com.davils.kortex.controlplane.api.model.ControlPlaneRole
import com.davils.kortex.controlplane.api.model.ControlPlaneRoleBinding
import com.davils.kortex.controlplane.api.model.ControlPlaneVerb
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain

private val readable: Set<ControlPlaneKind> = setOf(ControlPlaneKind.ENDPOINTSLICES, ControlPlaneKind.ACCESSPOLICIES)
private val reads: Set<ControlPlaneVerb> = setOf(ControlPlaneVerb.GET, ControlPlaneVerb.LIST, ControlPlaneVerb.WATCH)

internal class Authorizer(
    private val trustDomain: TrustDomain,
    private val admins: Set<String>,
    private val roles: Resources<ControlPlaneRole>,
    private val bindings: Resources<ControlPlaneRoleBinding>,
) {
    fun callerOf(principal: String?): Caller? {
        val id = principal?.let { text -> SpiffeId.parse(text).getOrNull() }
        return id?.takeIf { found -> found.memberOf(trustDomain) }?.let(::Caller)
    }

    suspend fun allows(caller: Caller?, kind: ControlPlaneKind, verb: ControlPlaneVerb): Boolean {
        val known = caller ?: return false
        val isBuiltIn = kind in readable && verb in reads
        return isBuiltIn || known.id.text in admins || isBound(known, kind, verb)
    }

    private suspend fun isBound(caller: Caller, kind: ControlPlaneKind, verb: ControlPlaneVerb): Boolean {
        val mine = itemsOf(bindings).filter { binding -> caller.id.text in binding.subjects }
        val held = mine.map(ControlPlaneRoleBinding::role).toSet()
        val granted = itemsOf(roles).filter { role -> role.metadata.name in held }
        return granted.any { role -> role.rules.any { rule -> kind in rule.kinds && verb in rule.verbs } }
    }

    private suspend fun <T> itemsOf(resources: Resources<T>): List<T> {
        val listed = resources.list()
        return listed.getOrNull()?.items.orEmpty()
    }
}
