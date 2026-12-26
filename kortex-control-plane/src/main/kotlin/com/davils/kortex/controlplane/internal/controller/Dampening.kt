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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal object Dampening {
    private val serving: ControlPlaneConditions = ControlPlaneConditions(serving = true, stale = false)

    fun next(
        previous: List<ControlPlaneSliceEndpoint>,
        instances: List<ControlPlaneInstance>,
        now: Instant,
        policy: DampeningPolicy,
        isPanicking: Boolean,
    ): List<ControlPlaneSliceEndpoint> {
        val known = instances.map { instance -> instance.metadata.name }.toSet()
        val current = instances.filter(::isTaking).map(::servingOf)
        val vanished = previous.filter { endpoint -> endpoint.instance !in known }
        val lost = vanished.map { endpoint -> lostOf(endpoint, now) }
        val expired = lost.filter { found -> isExpired(found, now, policy) }
        val share = (previous.size * policy.maxRemovalFraction).toInt().coerceAtLeast(1)
        val budget = share.takeUnless { isPanicking } ?: 0
        val oldest = expired.sortedBy { found -> found.since }
        val removable = oldest.take(budget)
        val removed = removable.map { found -> found.endpoint.instance }.toSet()
        val kept = lost.filter { found -> found.endpoint.instance !in removed }.map { found -> found.endpoint }
        return (current + kept).sortedBy { endpoint -> endpoint.instance }
    }

    fun isTaking(instance: ControlPlaneInstance): Boolean {
        val status = instance.status
        return status.ready && status.terminating != true
    }

    fun isPanic(previousReady: Int, ready: Int, policy: DampeningPolicy): Boolean =
        ready < previousReady * (1.0 - policy.panicThreshold)

    private fun servingOf(instance: ControlPlaneInstance): ControlPlaneSliceEndpoint {
        val spec = instance.spec
        val endpoint = spec.endpoint
        return ControlPlaneSliceEndpoint(
            instance = endpoint.instance,
            mesh = endpoint.mesh,
            ipc = endpoint.ipc,
            host = endpoint.host,
            version = spec.version,
            zone = spec.zone,
            weight = spec.weight,
            conditions = serving,
        )
    }

    private fun lostOf(endpoint: ControlPlaneSliceEndpoint, now: Instant): Lost {
        val latest = now.toEpochMilliseconds()
        val since = (endpoint.conditions.staleSince ?: latest).coerceAtMost(latest)
        val conditions = ControlPlaneConditions(serving = false, stale = true, staleSince = since)
        return Lost(endpoint = endpoint.copy(conditions = conditions), since = since)
    }

    private fun isExpired(lost: Lost, now: Instant, policy: DampeningPolicy): Boolean =
        (now.toEpochMilliseconds() - lost.since).milliseconds >= policy.staleRetention
}
