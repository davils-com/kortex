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
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val REVISION: Long = 7L
private const val ROLES: String = "roles"

class ControlPlaneLogsTest : FunSpec({
    context("the events of the control plane") {
        test("are written with a level that fits them and name only kinds, resources, cells and counts") {
            val events = listOf(
                ControlPlaneEvent.CacheSynced(kind = ROLES, revision = REVISION),
                ControlPlaneEvent.CacheResynced(kind = ROLES, revision = REVISION),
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
                ControlPlaneEvent.PeerConnected(cell = "cell-b"),
                ControlPlaneEvent.PeerLost(cell = "cell-b"),
            )
            val logs = Logs()
            events.forEach { event -> logs.log(event) }
            logs.entries.map { entry -> entry.first } shouldBe listOf(
                LogLevel.Info,
                LogLevel.Warn,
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
            )
            events.map { event -> event.toString() } shouldBe listOf(
                "CacheSynced(roles@7)",
                "CacheResynced(roles@7)",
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
            )
        }
    }
})
