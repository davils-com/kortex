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

package com.davils.kortex.agent

import com.davils.kollect.core.health.Health
import com.davils.kortex.agent.internal.ConfigTuning
import com.davils.kortex.agent.internal.FlagFeed
import com.davils.kortex.agent.internal.Tasks
import com.davils.kortex.core.flags.FlagDefinition
import com.davils.kortex.core.tuning.RemotePatch
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * The running [Agent] of a service.
 *
 * @property credentials the credentials of the service, which the agent renews.
 * @property discovery the discovery the agent fills, or null when it watches no endpoint slices.
 * @since 1.0.0
 */
public class MeshAgent internal constructor(
    public val credentials: MeshCredentials,
    public val discovery: MeshDiscovery?,
    private val tasks: Tasks,
    private val certificateHealth: () -> Health,
    private val registrationHealth: () -> Health = { Health.Up },
    private val admissionHealth: () -> Health = { Health.Up },
    private val tuning: ConfigTuning = ConfigTuning(""),
    private val flags: FlagFeed = FlagFeed(""),
) {
    /**
     * Whether the agent has listed the endpoint slices and the access policies it watches at least once.
     *
     * @since 1.0.0
     */
    public val isSynced: Boolean get() = tasks.isSynced

    /**
     * Whether the control plane holds the instance of this service now, as far as the agent knows.
     *
     * @since 1.0.0
     */
    public val isRegistered: Boolean get() = tasks.registration.isRegistered

    /**
     * The readiness the agent last reported to the control plane; null before the first report.
     *
     * @since 1.0.0
     */
    public val isReportedReady: Boolean? get() = tasks.registration.isReported

    override fun toString(): String = "MeshAgent(${credentials.subject}, synced=$isSynced, registered=$isRegistered)"

    internal fun certificateHealth(): Health = certificateHealth.invoke()

    internal fun registrationHealth(): Health = registrationHealth.invoke()

    internal fun admissionHealth(): Health = admissionHealth.invoke()

    internal fun patchesOf(section: String): Flow<RemotePatch?> = tuning.patchesOf(section)

    internal fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
        tuning.acknowledge(section = section, patch = patch, isApplied = isApplied)
    }

    internal fun flagDefinitions(): Flow<Collection<FlagDefinition>> = flags.definitions()

    internal fun begin(scope: CoroutineScope, dispatcher: CoroutineDispatcher) {
        tasks.begin(scope, dispatcher)
    }

    internal suspend fun withdraw(limit: Duration, settle: Duration) {
        tasks.withdraw(limit = limit, settle = settle)
    }

    internal fun stop() {
        tasks.stop()
    }
}
