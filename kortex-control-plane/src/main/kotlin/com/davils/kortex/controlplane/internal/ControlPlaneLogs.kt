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

private const val KIND: String = "kind"
private const val REVISION: String = "revision"
private const val READY: String = "ready"
private const val PREVIOUS: String = "previous"
private const val ROLLOUT: String = "rollout"
private const val CONFIG: String = "config"
private const val PHASE: String = "phase"
private const val CELL: String = "cell"

internal fun Logger.log(event: ControlPlaneEvent) {
    when (event) {
        is ControlPlaneEvent.CacheSynced -> {
            info {
                field(name = KIND, value = event.kind)
                field(name = REVISION, value = event.revision.toString())
                "The watch cache of a kind synced"
            }
        }

        is ControlPlaneEvent.CacheResynced -> {
            warn {
                field(name = KIND, value = event.kind)
                field(name = REVISION, value = event.revision.toString())
                "The watch cache of a kind read etcd again"
            }
        }

        is ControlPlaneEvent.WatcherEvicted -> {
            warn {
                field(name = KIND, value = event.kind)
                "A watcher fell behind and was cancelled"
            }
        }

        is ControlPlaneEvent.PanicEntered -> {
            warn {
                field(name = READY, value = event.ready.toString())
                field(name = PREVIOUS, value = event.previous.toString())
                "The endpoint controller holds every removal in a panic"
            }
        }

        ControlPlaneEvent.PanicExited -> {
            info { "The panic of the endpoint controller ended" }
        }

        is ControlPlaneEvent.RolloutTransitioned -> {
            info {
                field(name = ROLLOUT, value = event.rollout)
                field(name = PHASE, value = event.phase.toString())
                "A rollout moved to another phase"
            }
        }

        is ControlPlaneEvent.StagingTransitioned -> {
            info {
                field(name = CONFIG, value = event.config)
                field(name = PHASE, value = event.phase.toString())
                "A staged config moved to another phase"
            }
        }

        is ControlPlaneEvent.PeerConnected -> {
            info {
                field(name = CELL, value = event.cell)
                "The control plane of a peered cell answers"
            }
        }

        is ControlPlaneEvent.PeerLost -> {
            warn {
                field(name = CELL, value = event.cell)
                "The control plane of a peered cell stopped answering"
            }
        }
    }
}
