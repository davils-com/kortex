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

package com.davils.kortex.agent.internal

import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kortex.controlplane.api.client.ControlPlaneAccessClient
import com.davils.kortex.controlplane.api.client.ControlPlaneEndpointsClient
import com.davils.kortex.controlplane.api.model.ControlPlaneAccessPolicy
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneEventType
import com.davils.kortex.controlplane.api.operation.ControlPlaneListAccessPoliciesResult
import com.davils.kortex.controlplane.api.operation.ControlPlaneListEndpointSlicesResult
import kotlinx.coroutines.flow.map

internal fun <T> seenOf(type: ControlPlaneEventType, name: String?, resource: T?): Seen<T> {
    if (name == null) return Seen.Lost
    val put = resource?.takeIf { type == ControlPlaneEventType.PUT }?.let { found -> Seen.Put(name, found) }
    val deleted = Seen.Deleted(name).takeIf { type == ControlPlaneEventType.DELETED }
    return put ?: deleted ?: Seen.Lost
}

internal fun <E, T> seenOf(event: StreamEvent<E>, read: (E) -> Seen<T>): Seen<T> {
    val item = event as? StreamEvent.Item<E>
    return item?.let { found -> read(found.value) } ?: Seen.Lost
}

internal fun slicesOf(client: ControlPlaneEndpointsClient): Source<ControlPlaneEndpointSlice> = Source(
    list = {
        val listed = client.listEndpointSlices() as? ControlPlaneListEndpointSlicesResult.Ok
        listed?.let { found ->
            Listing(
                items = found.body.items.associateBy { slice -> slice.metadata.name },
                version = found.body.resourceVersion,
            )
        }
    },
    watch = { after ->
        client.watchEndpointSlicesStream(resourceVersion = after).map { event ->
            seenOf(event) { change -> seenOf(type = change.type, name = change.name, resource = change.resource) }
        }
    },
)

internal fun policiesOf(client: ControlPlaneAccessClient): Source<ControlPlaneAccessPolicy> = Source(
    list = {
        val listed = client.listAccessPolicies() as? ControlPlaneListAccessPoliciesResult.Ok
        listed?.let { found ->
            Listing(
                items = found.body.items.associateBy { policy -> policy.metadata.name },
                version = found.body.resourceVersion,
            )
        }
    },
    watch = { after ->
        client.watchAccessPoliciesStream(resourceVersion = after).map { event ->
            seenOf(event) { change -> seenOf(type = change.type, name = change.name, resource = change.resource) }
        }
    },
)
