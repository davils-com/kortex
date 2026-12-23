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

package com.davils.kortex.agent.internal

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.agent.AgentEvent

private const val NOT_AFTER: String = "notAfter"
private const val INSTANCE: String = "instance"
private const val FAILURE: String = "failure"
private const val ATTEMPT: String = "attempt"
private const val REMAINING: String = "remaining"

internal fun Logger.log(event: AgentEvent) {
    when (event) {
        is AgentEvent.CertificateRenewed -> {
            info {
                field(name = NOT_AFTER, value = event.notAfter.toString())
                "The certificate of the service was renewed"
            }
        }

        is AgentEvent.CertificateRenewalFailed -> {
            warn {
                field(name = FAILURE, value = event.failure.toString())
                field(name = ATTEMPT, value = event.attempt.toString())
                field(name = REMAINING, value = event.remaining.toString())
                "The certificate of the service could not be renewed"
            }
        }

        is AgentEvent.RegistrationLost -> {
            warn {
                field(name = INSTANCE, value = event.instance)
                "The control plane no longer confirms the instance of the service"
            }
        }

        is AgentEvent.RegistrationRestored -> {
            info {
                field(name = INSTANCE, value = event.instance)
                "The control plane confirms the instance of the service again"
            }
        }

        is AgentEvent.DrainOrdered -> {
            info {
                field(name = INSTANCE, value = event.instance)
                "The control plane ordered the instance to stop in an orderly way"
            }
        }

        is AgentEvent.CertificateExpired -> {
            error {
                field(name = NOT_AFTER, value = event.notAfter.toString())
                "The certificate of the service expired"
            }
        }
    }
}
