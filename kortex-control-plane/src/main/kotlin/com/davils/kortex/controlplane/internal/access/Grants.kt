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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb

internal class Grants(
    val roleRevision: Long,
    val bindingRevision: Long,
    private val bySubject: Map<String, Set<Pair<ControlPlaneKind, ControlPlaneVerb>>>,
) {
    fun allows(subject: String, kind: ControlPlaneKind, verb: ControlPlaneVerb): Boolean {
        val right = kind to verb
        return right in bySubject[subject].orEmpty()
    }

    companion object {
        fun of(
            roles: Collection<ControlPlaneRole>,
            bindings: Collection<ControlPlaneRoleBinding>,
            roleRevision: Long,
            bindingRevision: Long,
        ): Grants {
            val rights = roles.associate { role -> role.metadata.name to rightsOf(role) }
            val granted = bindings.flatMap { binding ->
                val held = rights[binding.role].orEmpty()
                binding.subjects.map { subject -> subject to held }
            }
            val bySubject = granted.groupBy(
                keySelector = { pair -> pair.first },
                valueTransform = { pair -> pair.second },
            )
            return Grants(
                roleRevision = roleRevision,
                bindingRevision = bindingRevision,
                bySubject = bySubject.mapValues { (_, sets) -> sets.flatten().toSet() },
            )
        }

        private fun rightsOf(role: ControlPlaneRole): Set<Pair<ControlPlaneKind, ControlPlaneVerb>> {
            val pairs = role.rules.flatMap { rule ->
                rule.kinds.flatMap { kind -> rule.verbs.map { verb -> kind to verb } }
            }
            return pairs.toSet()
        }
    }
}
