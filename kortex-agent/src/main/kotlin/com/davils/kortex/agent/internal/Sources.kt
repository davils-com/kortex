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

internal fun <E, T> seenOf(event: StreamEvent<E>, read: (E) -> Seen<T>): Seen<T> = when (event) {
    is StreamEvent.Item -> read(event.value)
    is StreamEvent.Malformed -> Seen.Lost
    is StreamEvent.Ended -> Seen.Ended(retryAfterOf(event.exchange))
}

internal fun slicesOf(client: ControlPlaneEndpointsClient): Source<ControlPlaneEndpointSlice> = Source(
    list = Paging<ControlPlaneListEndpointSlicesResult, ControlPlaneEndpointSlice>(
        nameOf = { found -> found.metadata.name },
        pageOf = { answer ->
            val body = (answer as? ControlPlaneListEndpointSlicesResult.Ok)?.body
            body?.run { Page(items = items, version = resourceVersion, next = `continue`) }
        },
        failureOf = { answer -> (answer as? ControlPlaneListEndpointSlicesResult.Failed)?.failure },
    ) { limit, token -> client.listEndpointSlices(limit = limit, `continue` = token) }::read,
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
    list = Paging<ControlPlaneListAccessPoliciesResult, ControlPlaneAccessPolicy>(
        nameOf = { found -> found.metadata.name },
        pageOf = { answer ->
            val body = (answer as? ControlPlaneListAccessPoliciesResult.Ok)?.body
            body?.run { Page(items = items, version = resourceVersion, next = `continue`) }
        },
        failureOf = { answer -> (answer as? ControlPlaneListAccessPoliciesResult.Failed)?.failure },
    ) { limit, token -> client.listAccessPolicies(limit = limit, `continue` = token) }::read,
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
    list = Paging<ControlPlaneListConfigsResult, ControlPlaneConfig>(
        nameOf = { found -> found.metadata.name },
        pageOf = { answer ->
            val body = (answer as? ControlPlaneListConfigsResult.Ok)?.body
            body?.run { Page(items = items, version = resourceVersion, next = `continue`) }
        },
        failureOf = { answer -> (answer as? ControlPlaneListConfigsResult.Failed)?.failure },
    ) { limit, token -> client.listConfigs(limit = limit, `continue` = token) }::read,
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
    list = Paging<ControlPlaneListFlagsResult, ControlPlaneFlag>(
        nameOf = { found -> found.metadata.name },
        pageOf = { answer ->
            val body = (answer as? ControlPlaneListFlagsResult.Ok)?.body
            body?.run { Page(items = items, version = resourceVersion, next = `continue`) }
        },
        failureOf = { answer -> (answer as? ControlPlaneListFlagsResult.Failed)?.failure },
    ) { limit, token -> client.listFlags(limit = limit, `continue` = token) }::read,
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
    list = Paging<ControlPlaneListTrustBundlesResult, ControlPlaneTrustBundle>(
        nameOf = { found -> found.metadata.name },
        pageOf = { answer ->
            val body = (answer as? ControlPlaneListTrustBundlesResult.Ok)?.body
            body?.run { Page(items = items, version = resourceVersion, next = `continue`) }
        },
        failureOf = { answer -> (answer as? ControlPlaneListTrustBundlesResult.Failed)?.failure },
    ) { limit, token -> client.listTrustBundles(limit = limit, `continue` = token) }::read,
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
