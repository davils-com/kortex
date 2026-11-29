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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.Txn
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

private const val BEATS: Int = 3

internal class EndpointController(
    private val client: StoreClient,
    private val instances: Resources<ControlPlaneInstance>,
    private val slices: Resources<ControlPlaneEndpointSlice>,
    private val leadership: Duration,
    private val member: ByteString,
) {
    private val beat: Duration = leadership / BEATS
    private val fence: Compare = Compare.Value(LEADER, Comparison.Equal, member)

    suspend fun run() {
        while (true) {
            elected()?.let { lease -> lead(lease) }
            delay(beat)
        }
    }

    suspend fun reconcile() {
        val listed = instances.list().getOrNull() ?: return
        val current = slices.list().getOrNull()?.items ?: return
        val ready = listed.items.filter { instance -> instance.status.ready }
        val desired = ready.groupBy { instance -> instance.spec.service }.mapValues { (_, members) ->
            endpointsOf(
                members,
            )
        }
        desired.forEach { (service, endpoints) ->
            val existing = current.firstOrNull { slice -> slice.metadata.name == service }
            if (existing?.endpoints != endpoints) {
                slices.put(
                    resource = sliceOf(service, endpoints, existing),
                    fence = fence,
                )
            }
        }
        val stale = current.filter { slice -> slice.metadata.name !in desired }
        stale.forEach { slice ->
            slices.delete(
                name = slice.metadata.name,
                version = slice.metadata.resourceVersion,
                fence = fence,
            )
        }
    }

    private suspend fun elected(): LeaseId? {
        val lease = client.grant(leadership).getOrNull() ?: return null
        val vacant = Compare.CreateRevision(LEADER, Comparison.Equal, Revision.NONE)
        val claim = Operation.Put(key = LEADER, value = member, lease = lease.id)
        val txn = Txn(compares = listOf(vacant), success = listOf(claim))
        val isElected = client.txn(txn).getOrNull()?.isSucceeded == true
        if (!isElected) client.revoke(lease.id)
        return lease.id.takeIf { isElected }
    }

    private suspend fun lead(lease: LeaseId) {
        coroutineScope {
            val changes = Channel<Unit>(Channel.CONFLATED)
            val watching = launch { instances.watch(null).collect { _ -> changes.trySend(Unit) } }
            while (client.keepAlive(lease).getOrNull() != null) {
                reconcile()
                withTimeoutOrNull(beat) { changes.receive() }
            }
            watching.cancel()
        }
    }

    private fun endpointsOf(members: List<ControlPlaneInstance>): List<ControlPlaneEndpoint> =
        members.map { instance -> instance.spec.endpoint }.sortedBy(ControlPlaneEndpoint::instance)

    private fun sliceOf(
        service: String,
        endpoints: List<ControlPlaneEndpoint>,
        existing: ControlPlaneEndpointSlice?,
    ): ControlPlaneEndpointSlice {
        val version = existing?.run { metadata.resourceVersion }
        val metadata = ControlPlaneMetadata(name = service, resourceVersion = version)
        return ControlPlaneEndpointSlice(metadata = metadata, endpoints = endpoints)
    }

    private companion object {
        private val LEADER: Key = Key.of("/kortex/control-plane/leader")
    }
}
