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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.addon.authservice.AuthEvent

private const val KIND: String = "kind"
private const val TENANT: String = "tenant"
private const val NAME: String = "name"

internal fun Logger.log(event: AuthEvent) {
    when (event) {
        is AuthEvent.MessagesDelayed -> {
            warn {
                field(name = KIND, value = event.kind)
                "Messages to the users cannot be sent and are tried again"
            }
        }

        is AuthEvent.MessageDropped -> {
            warn {
                field(name = KIND, value = event.kind)
                "A message to a user was given up"
            }
        }

        is AuthEvent.MaterialRotated -> {
            info {
                field(name = NAME, value = event.name)
                "New keys or certificates are in use"
            }
        }

        is AuthEvent.SigningKeysChanged -> {
            info {
                field(name = TENANT, value = event.tenant)
                "The keys that sign the tokens of a tenant changed"
            }
        }

        is AuthEvent.EmergencyAccess -> {
            warn {
                field(name = TENANT, value = event.tenant)
                "A user took an emergency role"
            }
        }

        is AuthEvent.MaterialRefused -> {
            warn {
                field(name = NAME, value = event.name)
                field(name = "reason", value = event.reason)
                "New keys or certificates were refused, the last good ones stay in use"
            }
        }
    }
}
