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
package com.davils.kortex.controlplane.internal

import com.davils.kore.kheck.LogLevel
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val REVISION: Long = 7L
private const val ROLES: String = "roles"
private const val PEER: String = "cell-b"

class ControlPlaneLogsTest : FunSpec({
    context("the events of the control plane") {
        test("are written with a level that fits them and name only kinds, resources, cells and counts") {
            val events = listOf(
                ControlPlaneEvent.CacheSynced(kind = ROLES, revision = REVISION),
                ControlPlaneEvent.CacheResynced(kind = ROLES, revision = REVISION),
                ControlPlaneEvent.EntryUnreadable(kind = ROLES, name = "reader", revision = REVISION),
                ControlPlaneEvent.EndpointsOmitted(service = ORDERS, count = 1),
                ControlPlaneEvent.CacheOutdated(kind = ROLES, revision = REVISION),
                ControlPlaneEvent.CacheRewound(kind = ROLES, from = REVISION, revision = 1L),
                ControlPlaneEvent.WatcherEvicted(kind = ROLES),
                ControlPlaneEvent.PanicEntered(ready = 1, previous = 4),
                ControlPlaneEvent.PanicExited,
                ControlPlaneEvent.RolloutTransitioned(
                    rollout = "orders-2",
                    phase = ControlPlaneRolloutPhase.ROLLEDBACK,
                ),
                ControlPlaneEvent.StagingTransitioned(
                    config = "orders-clients",
                    phase = ControlPlaneStagingStatusPhase.ROLLED_BACK,
                ),
                ControlPlaneEvent.FleetTransitioned(fleet = ORDERS, condition = ControlPlaneFleetCondition.MET),
                ControlPlaneEvent.FleetTransitioned(fleet = ORDERS, condition = ControlPlaneFleetCondition.DEGRADED),
                ControlPlaneEvent.FleetTransitioned(fleet = ORDERS, condition = ControlPlaneFleetCondition.SURPLUS),
                ControlPlaneEvent.FleetTransitioned(fleet = ORDERS, condition = ControlPlaneFleetCondition.UNAVAILABLE),
                ControlPlaneEvent.DrainOrdered(instance = "first", service = ORDERS, by = "operator"),
                ControlPlaneEvent.PeerConnected(cell = PEER),
                ControlPlaneEvent.PeerLost(cell = PEER),
                ControlPlaneEvent.TrustBundleRefused(cell = PEER, reason = TrustBundleRefusal.Chain),
                ControlPlaneEvent.PeerImportLimited(cell = PEER),
                ControlPlaneEvent.LeadershipFailed(code = "PERMISSION_DENIED"),
                ControlPlaneEvent.LeaderWorkFailed(work = "rollouts", subject = "orders-2"),
                ControlPlaneEvent.LeaderWorkFailed(work = "federation", subject = null),
                ControlPlaneEvent.InstanceLimitReached(service = ORDERS, limit = 1),
                ControlPlaneEvent.WatchLimitReached(service = ORDERS, limit = 1),
                ControlPlaneEvent.ConfigRefused(config = "orders-clients", service = ORDERS, instance = "first"),
            )
            val logs = Logs()
            events.forEach { event -> logs.log(event) }
            logs.entries.map { entry -> entry.first } shouldBe listOf(
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Error,
                LogLevel.Error,
                LogLevel.Warn,
                LogLevel.Error,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Error,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Error,
                LogLevel.Error,
                LogLevel.Error,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Warn,
            )
            events.map { event -> event.toString() } shouldBe listOf(
                "CacheSynced(roles@7)",
                "CacheResynced(roles@7)",
                "EntryUnreadable(roles/reader@7)",
                "EndpointsOmitted(orders, count=1)",
                "CacheOutdated(roles@7)",
                "CacheRewound(roles@7->1)",
                "WatcherEvicted(roles)",
                "PanicEntered(ready=1, previous=4)",
                "PanicExited",
                "RolloutTransitioned(orders-2, ${ControlPlaneRolloutPhase.ROLLEDBACK})",
                "StagingTransitioned(orders-clients, ${ControlPlaneStagingStatusPhase.ROLLED_BACK})",
                "FleetTransitioned(orders, met)",
                "FleetTransitioned(orders, degraded)",
                "FleetTransitioned(orders, surplus)",
                "FleetTransitioned(orders, unavailable)",
                "DrainOrdered(first, orders, by=operator)",
                "PeerConnected(cell-b)",
                "PeerLost(cell-b)",
                "TrustBundleRefused(cell-b, Chain)",
                "PeerImportLimited(cell-b)",
                "LeadershipFailed(PERMISSION_DENIED)",
                "LeaderWorkFailed(rollouts, orders-2)",
                "LeaderWorkFailed(federation)",
                "InstanceLimitReached(orders, limit=1)",
                "WatchLimitReached(orders, limit=1)",
                "ConfigRefused(orders-clients, orders/first)",
            )
        }
    }
})
