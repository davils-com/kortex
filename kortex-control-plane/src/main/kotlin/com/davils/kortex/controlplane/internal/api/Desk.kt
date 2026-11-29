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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.api.model.ControlPlaneVerb
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.controlplane.internal.registry.Resources
import kotlinx.coroutines.flow.Flow

internal class Desk<T>(
    private val resources: Resources<T>,
    private val kind: Kind<T>,
    private val authorizer: Authorizer,
) {
    suspend fun list(): Outcome<Listed<T>, ControlPlaneFailure> = guarded(ControlPlaneVerb.LIST) { resources.list() }

    suspend fun watch(after: Long?): Outcome<Flow<Change<T>>, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.WATCH) { Outcome.Success(resources.watch(after)) }

    suspend fun get(name: String): Outcome<T, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.GET) { resources.get(name).map { stored -> stored.resource } }

    suspend fun put(name: String, resource: T): Outcome<T, ControlPlaneFailure> = guarded(ControlPlaneVerb.PUT) {
        val isNamed = kind.nameOf(resource) == name
        Outcome.Failure(ControlPlaneFailure.Invalid).takeUnless { isNamed } ?: resources.put(resource)
    }

    suspend fun delete(name: String, version: Long?): Outcome<Unit, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.DELETE) { resources.delete(name, version) }

    private suspend fun <R> guarded(
        verb: ControlPlaneVerb,
        block: suspend () -> Outcome<R, ControlPlaneFailure>,
    ): Outcome<R, ControlPlaneFailure> {
        val caller = authorizer.callerOf(currentPrincipal()?.id)
        val isAllowed = authorizer.allows(caller, kind.name, verb)
        if (!isAllowed) return Outcome.Failure(ControlPlaneFailure.Denied)
        return block()
    }
}
