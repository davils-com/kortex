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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kortex.controlplane.internal.controller.LeaderTask
import com.davils.kortex.controlplane.internal.fleet.FleetController
import com.davils.kortex.controlplane.internal.rollout.RolloutJudge
import com.davils.kortex.controlplane.internal.staged.StagedController

internal fun leaderTasks(
    judge: RolloutJudge,
    staged: StagedController,
    fleets: FleetController,
    federation: FederationController,
): List<LeaderTask> = listOf(
    LeaderTask(name = RolloutJudge.WORK, begin = judge::begin) { fence -> judge.tick(fence) },
    LeaderTask(name = StagedController.WORK, begin = staged::begin) { fence -> staged.tick(fence) },
    LeaderTask(name = FleetController.WORK) { fence -> fleets.tick(fence) },
    LeaderTask(name = FederationController.WORK, begin = federation::begin) { fence -> federation.start(this, fence) },
)
