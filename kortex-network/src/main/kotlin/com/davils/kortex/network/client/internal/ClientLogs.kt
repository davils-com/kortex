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

package com.davils.kortex.network.client.internal

import com.davils.kapi.runtime.client.ClientEvent
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.debug
import com.davils.kore.kheck.record.LogEventBuilder
import com.davils.kore.kheck.warn
import com.davils.kortex.network.internal.Repeats

private const val SERVICE: String = "service"
private const val OPERATION: String = "kapi.operation"
private const val OMITTED: String = "omitted"
private const val ATTEMPT: String = "attempt"

internal fun Logger.log(event: ClientEvent, repeats: Repeats) {
    when (event) {
        is ClientEvent.Retrying -> {
            debug {
                called(event)
                field(name = ATTEMPT, value = event.attempt)
                "A call is repeated"
            }
        }

        is ClientEvent.Reconnecting -> {
            debug {
                called(event)
                field(name = ATTEMPT, value = event.attempt)
                "A stream is opened again"
            }
        }

        is ClientEvent.Redirected -> {
            debug {
                called(event)
                "A call follows a redirect"
            }
        }

        is ClientEvent.Refreshed -> {
            refreshed(event, repeats)
        }
    }
}

private fun Logger.refreshed(event: ClientEvent.Refreshed, repeats: Repeats) {
    val omitted = repeats.takeUnless { event.isRefreshed }?.omittedOf("${event.api} ${event.operation}") ?: return
    warn {
        called(event)
        field(name = OMITTED, value = omitted)
        "The credentials of a call could not be refreshed"
    }
}

private fun LogEventBuilder.called(event: ClientEvent) {
    field(name = SERVICE, value = event.api)
    field(name = OPERATION, value = event.operation)
}
