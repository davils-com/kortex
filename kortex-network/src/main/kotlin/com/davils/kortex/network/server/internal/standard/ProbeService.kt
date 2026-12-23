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

package com.davils.kortex.network.server.internal.standard

import com.davils.kaddon.core.HostIdentity
import com.davils.kollect.core.health.HealthReport
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.MemberReport
import com.davils.kortex.network.api.system.model.SystemCheck
import com.davils.kortex.network.api.system.model.SystemHealth
import com.davils.kortex.network.api.system.model.SystemStatus
import com.davils.kortex.network.api.system.operation.SystemLiveResponse
import com.davils.kortex.network.api.system.operation.SystemReadyResponse
import com.davils.kortex.network.api.system.operation.SystemStartupResponse
import com.davils.kortex.network.api.system.server.SystemHealthService
import com.davils.kortex.network.server.standard.HealthReports
import kotlinx.coroutines.Deferred

internal class ProbeService(
    private val identity: HostIdentity,
    private val reports: Deferred<HealthReports>,
    private val isDetailed: Boolean,
) : SystemHealthService {
    override suspend fun live(): SystemLiveResponse {
        val health = healthOf(reports.await().liveness())
        if (health.status == SystemStatus.FAIL) return SystemLiveResponse.ServiceUnavailable(health)
        return SystemLiveResponse.Ok(health)
    }

    override suspend fun ready(): SystemReadyResponse {
        val health = healthOf(reports.await().readiness())
        if (health.status == SystemStatus.FAIL) return SystemReadyResponse.ServiceUnavailable(health)
        return SystemReadyResponse.Ok(health)
    }

    override suspend fun startup(): SystemStartupResponse {
        val health = healthOf(reports.await().startup())
        if (health.status == SystemStatus.FAIL) return SystemStartupResponse.ServiceUnavailable(health)
        return SystemStartupResponse.Ok(health)
    }

    private fun healthOf(report: HealthReport): SystemHealth = SystemHealth(
        status = statusOf(report.status),
        version = identity.version.toString(),
        serviceId = identity.name,
        releaseId = identity.instance.toString(),
        checks = checksOf(report).takeIf { isDetailed },
    )

    private fun checksOf(report: HealthReport): Map<String, List<SystemCheck>> {
        val members = report.members.take(MAX_CHECKS)
        return members.associate(::checkOf)
    }

    private fun checkOf(member: MemberReport): Pair<String, List<SystemCheck>> {
        val reasons = member.reasons.joinToString().take(MAX_OUTPUT)
        val output = reasons.takeIf { found -> found.isNotEmpty() }
        val check = SystemCheck(status = statusOf(member.status), output = output)
        return member.path to listOf(check)
    }

    private fun statusOf(status: HealthStatus): SystemStatus = when (status) {
        HealthStatus.Up -> SystemStatus.PASS
        HealthStatus.Degraded -> SystemStatus.WARN
        HealthStatus.Down -> SystemStatus.FAIL
    }

    private companion object {
        private const val MAX_CHECKS: Int = 256
        private const val MAX_OUTPUT: Int = 256
    }
}
