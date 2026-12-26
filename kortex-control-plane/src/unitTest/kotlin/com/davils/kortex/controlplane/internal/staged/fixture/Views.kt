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

package com.davils.kortex.controlplane.internal.staged.fixture

import com.davils.kortex.controlplane.internal.staged.StageView
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal const val VIEWED_AT: Long = 1_800_000_000_000L

internal fun viewOf(
    ready: Collection<String>,
    acknowledged: Map<String, ControlPlaneSignals> = emptyMap(),
    held: Duration = Duration.ZERO,
    failing: Duration? = null,
    known: Collection<String> = ready,
): StageView = StageView(
    known = known.toSet(),
    ready = ready.toSet(),
    acknowledged = acknowledged,
    held = held,
    failing = failing,
    grace = 30.seconds,
    at = VIEWED_AT,
)
