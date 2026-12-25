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
private const val STATUS: String = "status"
private const val CODE: String = "code"
private const val RESOURCE: String = "resource"
private const val REASON: String = "reason"

internal fun Logger.log(event: AgentEvent) {
    when (event) {
        is AgentEvent.CertificateRenewed -> logRenewed(event)
        is AgentEvent.CertificateRenewalFailed -> logRenewalFailed(event)
        is AgentEvent.AnchorsNotRead -> logNotRead(event)
        is AgentEvent.RegistrationRefused -> logRefused(event)
        is AgentEvent.DeregistrationFailed -> logStranded(event)
        is AgentEvent.RegistrationLost -> logLost(event)
        is AgentEvent.RegistrationRestored -> logRestored(event)
        is AgentEvent.DrainOrdered -> logDrain(event)
        is AgentEvent.ListFailed -> logUnlisted(event)
        is AgentEvent.CertificateExpired -> logExpired(event)
    }
}

private fun Logger.logRenewed(event: AgentEvent.CertificateRenewed) {
    info {
        field(name = NOT_AFTER, value = event.notAfter.toString())
        "The certificate of the service was renewed"
    }
}

private fun Logger.logRenewalFailed(event: AgentEvent.CertificateRenewalFailed) {
    warn {
        field(name = FAILURE, value = event.failure.toString())
        field(name = ATTEMPT, value = event.attempt.toString())
        field(name = REMAINING, value = event.remaining.toString())
        "The certificate of the service could not be renewed"
    }
}

private fun Logger.logNotRead(event: AgentEvent.AnchorsNotRead) {
    warn {
        field(name = FAILURE, value = event.failure.toString())
        "The anchors of the mesh could not be read or were not taken"
    }
}

private fun Logger.logRefused(event: AgentEvent.RegistrationRefused) {
    warn {
        field(name = INSTANCE, value = event.instance)
        field(name = STATUS, value = event.status.toString())
        field(name = CODE, value = event.code)
        "The control plane refused the instance of the service"
    }
}

private fun Logger.logStranded(event: AgentEvent.DeregistrationFailed) {
    warn {
        field(name = INSTANCE, value = event.instance)
        "The instance of the service could not be taken off the control plane"
    }
}

private fun Logger.logLost(event: AgentEvent.RegistrationLost) {
    warn {
        field(name = INSTANCE, value = event.instance)
        "The control plane does not confirm the instance of the service"
    }
}

private fun Logger.logRestored(event: AgentEvent.RegistrationRestored) {
    info {
        field(name = INSTANCE, value = event.instance)
        "The control plane confirms the instance of the service again"
    }
}

private fun Logger.logDrain(event: AgentEvent.DrainOrdered) {
    info {
        field(name = INSTANCE, value = event.instance)
        "The control plane ordered the instance to stop in an orderly way"
    }
}

private fun Logger.logUnlisted(event: AgentEvent.ListFailed) {
    warn {
        field(name = RESOURCE, value = event.resource)
        field(name = REASON, value = event.reason)
        "The agent could not read a list of the control plane"
    }
}

private fun Logger.logExpired(event: AgentEvent.CertificateExpired) {
    error {
        field(name = NOT_AFTER, value = event.notAfter.toString())
        "The certificate of the service expired"
    }
}
