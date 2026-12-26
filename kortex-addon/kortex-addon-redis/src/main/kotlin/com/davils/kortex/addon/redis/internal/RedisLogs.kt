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

package com.davils.kortex.addon.redis.internal

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.addon.redis.RedisEvent

private const val SERVER: String = "server"

internal fun Logger.log(event: RedisEvent) {
    when (event) {
        is RedisEvent.Reached -> {
            info {
                field(name = SERVER, value = event.server)
                field(name = "topology", value = "${event.topology}")
                "The service reached Redis"
            }
        }

        is RedisEvent.TlsRotated -> {
            info {
                field(name = SERVER, value = event.server)
                field(name = "expiresAt", value = "${event.expiresAt ?: "none"}")
                "New certificates of Redis are in use"
            }
        }

        is RedisEvent.TlsRefused -> {
            warn {
                field(name = SERVER, value = event.server)
                field(name = "reason", value = event.reason)
                "New certificates of Redis were refused, the last good ones stay in use"
            }
        }

        is RedisEvent.Interrupted -> {
            warn {
                field(name = SERVER, value = event.server)
                field(name = "timeout", value = "${event.timeout}")
                "The connections to Redis were closed while calls were in flight"
            }
        }
    }
}
