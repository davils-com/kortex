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

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "control-plane"
private const val ROOTS: String = "/federationRoots"

/**
 * The section `control-plane` of the configuration of a service, which configures [ControlPlane] from a
 * [ControlPlaneModel].
 *
 * ```kotlin
 * val registry = ControlPlaneSection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(ControlPlane, registry)
 * }
 * ```
 *
 * The section holds no key material: the control plane serves on the mesh listener of the section `server` and
 * reaches etcd through the section `etcd`.
 *
 * @since 1.0.0
 */
public val ControlPlaneSection: Section<ControlPlaneModel, ControlPlaneBuilder> =
    section(configuration<ControlPlaneModel>(SECTION) { validated() }) { model ->
        val roots = certificates(names = model.federationRoots, at = ROOTS)
        val primitives = materials.crypto.takeIf { roots.isNotEmpty() }
        configure {
            federationRoots = roots
            primitives?.let { found -> crypto = found }
            trustDomain = model.trustDomain
            instanceTtl = model.instanceTtl
            leadership = model.leadership
            cell = model.cell
            region = model.region
            model.zones.forEach { name -> zone(name) }
            model.admins.forEach { id -> admin(id) }
        }
    }
