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

package com.davils.kortex.controlplane

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.internal.access.Grants
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb

/**
 * The rights the role bindings give every subject, indexed as the authorizer of the control plane indexes them, so
 * that the benchmarks of Kortex can measure a check.
 *
 * Shared between the modules of Kortex; not meant for consumers. Immutable and thread-safe.
 *
 * @param roles the roles.
 * @param bindings the role bindings.
 * @since 1.0.0
 */
@DavilsInternal
public class AccessIndex(roles: List<ControlPlaneRole>, bindings: List<ControlPlaneRoleBinding>) {
    private val grants: Grants = Grants.of(roles = roles, bindings = bindings, roleRevision = 0L, bindingRevision = 0L)

    /**
     * Tells whether [subject] may do [verb] on [kind].
     *
     * @param subject the SPIFFE id of the caller.
     * @param kind the kind of the resource.
     * @param verb the verb.
     * @return whether a role binding allows it.
     * @since 1.0.0
     */
    public fun allows(subject: String, kind: ControlPlaneKind, verb: ControlPlaneVerb): Boolean =
        grants.allows(subject = subject, kind = kind, verb = verb)
}
