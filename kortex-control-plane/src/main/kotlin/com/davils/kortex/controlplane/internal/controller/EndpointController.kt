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
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.registry.coordinated
import com.davils.kvant.concurrency.Session
import com.davils.kvant.concurrency.lock.mutex
import com.davils.kvant.concurrency.session
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

private const val BEATS: Int = 3

internal class EndpointController(
    private val client: EtcdClient,
    private val instances: Resources<ControlPlaneInstance>,
    private val slices: Resources<ControlPlaneEndpointSlice>,
    private val leadership: Duration,
    private val held: Leadership = Leadership(),
) {
    private val beat: Duration = leadership / BEATS

    suspend fun run() {
        while (true) {
            campaign()
            delay(beat)
        }
    }

    suspend fun reconcile(fence: Fence) {
        val listed = instances.list().getOrNull() ?: return
        val current = slices.list().getOrNull()?.items ?: return
        val ready = listed.items.filter { instance -> instance.status.ready }
        val desired = ready.groupBy { instance -> instance.spec.service }.mapValues { (_, members) ->
            endpointsOf(members)
        }
        desired.forEach { (service, endpoints) ->
            val existing = current.firstOrNull { slice -> slice.metadata.name == service }
            if (existing?.endpoints != endpoints) {
                slices.put(resource = sliceOf(service, endpoints, existing), fence = fence)
            }
        }
        val stale = current.filter { slice -> slice.metadata.name !in desired }
        stale.forEach { slice ->
            slices.delete(name = slice.metadata.name, version = slice.metadata.resourceVersion, fence = fence)
        }
    }

    private suspend fun campaign() {
        coordinated {
            coroutineScope {
                val session = client.session(this) { ttl = leadership }
                try {
                    val mutex = session.mutex(LEADER)
                    mutex.lock()
                    lead(session, Fence(key = mutex.key, revision = mutex.revision))
                } finally {
                    withContext(NonCancellable) { coordinated { session.close() } }
                }
            }
        }
    }

    private suspend fun lead(session: Session, fence: Fence) {
        coroutineScope {
            val changes = Channel<Unit>(Channel.CONFLATED)
            val watching = launch { instances.watch(null).collect { _ -> changes.trySend(Unit) } }
            held.taken()
            val leading = launch {
                while (true) {
                    reconcile(fence)
                    withTimeoutOrNull(beat) { changes.receive() }
                }
            }
            try {
                session.awaitDone()
            } finally {
                held.lost()
                leading.cancel()
                watching.cancel()
            }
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
        private const val LEADER: String = "/kortex/control-plane/leader"
    }
}
