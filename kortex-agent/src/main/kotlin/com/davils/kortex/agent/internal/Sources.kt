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
import com.davils.kortex.network.api.controlplane.client.ControlPlaneAccessClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneConfigsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFederationClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFlagsClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEventType
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListAccessPoliciesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListConfigsResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFlagsResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListTrustBundlesResult
import kotlinx.coroutines.flow.map

internal fun <T> seenOf(type: ControlPlaneEventType, name: String?, resource: T?, revision: Long = 0L): Seen<T> {
    val bookmark = Seen.Bookmark(revision).takeIf { type == ControlPlaneEventType.BOOKMARK }
    return bookmark ?: changeOf(type = type, name = name, resource = resource, revision = revision)
}

private fun <T> changeOf(type: ControlPlaneEventType, name: String?, resource: T?, revision: Long): Seen<T> {
    if (name == null) return Seen.Lost
    val put = resource?.takeIf { type == ControlPlaneEventType.PUT }?.let { found -> Seen.Put(name, found, revision) }
    val deleted = Seen.Deleted(name, revision).takeIf { type == ControlPlaneEventType.DELETED }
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
            seenOf(event) { change ->
                seenOf(
                    type = change.type,
                    name = change.name,
                    resource = change.resource,
                    revision = change.resourceVersion,
                )
            }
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
            seenOf(event) { change ->
                seenOf(
                    type = change.type,
                    name = change.name,
                    resource = change.resource,
                    revision = change.resourceVersion,
                )
            }
        }
    },
)

internal fun configsOf(client: ControlPlaneConfigsClient): Source<ControlPlaneConfig> = Source(
    list = {
        val listed = client.listConfigs() as? ControlPlaneListConfigsResult.Ok
        listed?.let { found ->
            Listing(
                items = found.body.items.associateBy { config -> config.metadata.name },
                version = found.body.resourceVersion,
            )
        }
    },
    watch = { after ->
        client.watchConfigsStream(resourceVersion = after).map { event ->
            seenOf(event) { change ->
                seenOf(
                    type = change.type,
                    name = change.name,
                    resource = change.resource,
                    revision = change.resourceVersion,
                )
            }
        }
    },
)

internal fun flagsOf(client: ControlPlaneFlagsClient): Source<ControlPlaneFlag> = Source(
    list = {
        val listed = client.listFlags() as? ControlPlaneListFlagsResult.Ok
        listed?.let { found ->
            Listing(
                items = found.body.items.associateBy { flag -> flag.metadata.name },
                version = found.body.resourceVersion,
            )
        }
    },
    watch = { after ->
        client.watchFlagsStream(resourceVersion = after).map { event ->
            seenOf(event) { change ->
                seenOf(
                    type = change.type,
                    name = change.name,
                    resource = change.resource,
                    revision = change.resourceVersion,
                )
            }
        }
    },
)

internal fun trustBundlesOf(client: ControlPlaneFederationClient): Source<ControlPlaneTrustBundle> = Source(
    list = {
        val listed = client.listTrustBundles() as? ControlPlaneListTrustBundlesResult.Ok
        listed?.let { found ->
            Listing(
                items = found.body.items.associateBy { bundle -> bundle.metadata.name },
                version = found.body.resourceVersion,
            )
        }
    },
    watch = { after ->
        client.watchTrustBundlesStream(resourceVersion = after).map { event ->
            seenOf(event) { change ->
                seenOf(
                    type = change.type,
                    name = change.name,
                    resource = change.resource,
                    revision = change.resourceVersion,
                )
            }
        }
    },
)
