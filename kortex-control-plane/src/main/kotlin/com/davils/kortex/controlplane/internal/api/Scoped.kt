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

import com.davils.kortex.controlplane.internal.access.Access
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformWhile

internal class Scoped<T>(private val kind: Kind<T>, private val authorizer: Authorizer, private val access: Access) {
    fun listed(listed: Listed<T>): Listed<T> = Listed(
        items = listed.items.filter { resource -> kind.isWithin(resource, access.scope) },
        revision = listed.revision,
        next = listed.next,
    )

    fun watched(changes: Flow<Change<T>>): Flow<Change<T>> = changes.transformWhile { change ->
        val isStanding = authorizer.isStanding(access, kind.name, ControlPlaneVerb.WATCH)
        val shown = changeOf(change).takeIf { isStanding } ?: Change.Cancelled(revision = NO_REVISION)
        emit(shown)
        isStanding
    }

    private fun changeOf(change: Change<T>): Change<T> {
        val put = change as? Change.Put<T> ?: return change
        val isShown = kind.isWithin(put.resource, access.scope)
        return put.takeIf { isShown } ?: Change.Deleted(revision = put.revision, name = kind.nameOf(put.resource))
    }

    private companion object {
        private const val NO_REVISION: Long = 0L
    }
}
