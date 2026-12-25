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

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.controlplane.ControlPlaneEvent

private const val CONFIG: String = "config"
private const val INSTANCE: String = "instance"
private const val SERVICE: String = "service"
private const val PHASE: String = "phase"

internal fun Logger.logStagingTransitioned(event: ControlPlaneEvent.StagingTransitioned) {
    info {
        field(name = CONFIG, value = event.config)
        field(name = PHASE, value = event.phase.toString())
        "A staged config moved to another phase"
    }
}

internal fun Logger.logConfigRefused(event: ControlPlaneEvent.ConfigRefused) {
    warn {
        field(name = CONFIG, value = event.config)
        field(name = SERVICE, value = event.service)
        field(name = INSTANCE, value = event.instance)
        "An instance refused a config and goes on with what it had"
    }
}
