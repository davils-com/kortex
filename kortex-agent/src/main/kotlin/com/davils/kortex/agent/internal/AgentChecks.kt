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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.agent.AgentBuilder
import com.davils.kortex.agent.ViolationCodes
import com.davils.kortex.network.enrollment.MeshKeyTypes
import com.davils.krypt.core.algorithm.KeyType
import kotlin.reflect.KProperty0
import kotlin.time.Duration

private const val MAX_NAME_LENGTH: Int = 253
private const val MILLIS_PER_SECOND: Long = 1_000L
private const val HOST_MESSAGE: String = "must name the host of the mesh listener, in at most 253 characters"
private const val HOST_ID_MESSAGE: String = "must be null or a name of at most 253 characters"
private const val ZONE_MESSAGE: String = "must be null or a label of the domain name system"
private const val SERVICE_MESSAGE: String = "must be the name of a service, such as control-plane"
private const val REFRESH_MESSAGE: String = "must be between a second and an hour"
private const val TTL_MESSAGE: String = "must be whole seconds between two seconds and five minutes"
private const val HEARTBEAT_MESSAGE: String =
    "must be between 100 milliseconds and one minute, and fit twice into the time to live even when a fifth longer"
private const val BEATS: Int = 2

private val labels: Regex = Regex("[a-z0-9]([-a-z0-9]{0,61}[a-z0-9])?")

internal fun ValidationScope.checkPlace(
    host: KProperty0<String>,
    hostId: KProperty0<String?>,
    zone: KProperty0<String?>,
) {
    val isHosted = host.get().isNotBlank() && host.get().length <= MAX_NAME_LENGTH
    if (!isHosted) fail(host, HOST_MESSAGE, ViolationCodes.MISSING)
    val isHostIdFitting = hostId.get()?.run { length in 1..MAX_NAME_LENGTH } != false
    if (!isHostIdFitting) fail(hostId, HOST_ID_MESSAGE, ViolationCodes.INVALID)
    val isZoneFitting = zone.get()?.let(labels::matches) != false
    if (!isZoneFitting) fail(zone, ZONE_MESSAGE, ViolationCodes.INVALID)
}

internal fun ValidationScope.checkServices(vararg services: KProperty0<String>) {
    services.filterNot { service -> labels.matches(service.get()) }.forEach { service ->
        fail(service, SERVICE_MESSAGE, ViolationCodes.INVALID)
    }
}

internal fun ValidationScope.checkKeyType(keyType: KProperty0<KeyType>) {
    if (keyType.get() !in MeshKeyTypes.allowed) fail(keyType, MeshKeyTypes.message, ViolationCodes.INVALID)
}

internal fun ValidationScope.checkTimes(
    heartbeat: KProperty0<Duration>,
    instanceTtl: KProperty0<Duration>,
    bundleRefresh: KProperty0<Duration>,
) {
    val ttl = instanceTtl.get()
    val interval = heartbeat.get()
    val isKept = interval * LONGEST_PAUSE * BEATS <= ttl
    val isBeating = isKept && interval in AgentBuilder.MIN_HEARTBEAT..AgentBuilder.MAX_HEARTBEAT
    if (!isBeating) fail(heartbeat, HEARTBEAT_MESSAGE, ViolationCodes.OUT_OF_RANGE)
    val isRefreshing = bundleRefresh.get() in AgentBuilder.MIN_BUNDLE_REFRESH..AgentBuilder.MAX_BUNDLE_REFRESH
    if (!isRefreshing) fail(bundleRefresh, REFRESH_MESSAGE, ViolationCodes.OUT_OF_RANGE)
    val isLiving = ttl in AgentBuilder.MIN_INSTANCE_TTL..AgentBuilder.MAX_INSTANCE_TTL &&
        ttl.inWholeMilliseconds % MILLIS_PER_SECOND == 0L
    if (!isLiving) fail(instanceTtl, TTL_MESSAGE, ViolationCodes.OUT_OF_RANGE)
}
