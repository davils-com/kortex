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

package com.davils.kortex.network.server.internal.admission

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.network.internal.Repeats
import com.davils.kortex.network.server.ServerEvent
import com.davils.kortex.network.server.internal.failure.failed

private const val LISTENER: String = "listener"
private const val CALL_FAILED: String = "A route of the server failed unexpectedly"
private const val TROUBLED: String = "The engine of the listener reported a problem"

internal fun Logger.log(event: ServerEvent, repeats: Repeats) {
    when (event) {
        is ServerEvent.SheddingStarted -> {
            warn {
                field(name = LISTENER, value = event.exposure.name.lowercase())
                "The listener is overloaded and refuses calls"
            }
        }

        is ServerEvent.SheddingStopped -> {
            info {
                field(name = LISTENER, value = event.exposure.name.lowercase())
                "The listener is no longer overloaded"
            }
        }

        is ServerEvent.HandshakesRefused -> {
            warn {
                field(name = LISTENER, value = event.exposure.name.lowercase())
                "The listener refuses TLS handshakes"
            }
        }

        is ServerEvent.CallFailed -> {
            failed(exposure = event.exposure, failureType = event.failureType, message = CALL_FAILED, repeats = repeats)
        }

        is ServerEvent.EngineTroubled -> {
            failed(exposure = event.exposure, failureType = event.failureType, message = TROUBLED, repeats = repeats)
        }
    }
}
