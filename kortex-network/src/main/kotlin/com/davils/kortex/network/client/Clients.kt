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

package com.davils.kortex.network.client

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.client.ClientEvent
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.core.tuning.tunable
import com.davils.kortex.network.client.internal.log
import com.davils.kortex.network.internal.Repeats

/**
 * The clients a service calls the other services with: on the mesh with mutual TLS of krypt and on the same host
 * over the IPC of Konnect, spread across the instances of each service, with the resilience of kapi and the trace and
 * the deadline of the calling coroutine sent along.
 *
 * The instance is [ServiceClients]. The endpoints come from the targets of the configuration and from its
 * [Discovery]; nothing is read from the environment or the file system. The clients are closed when the addon stops,
 * after the listeners drained and every addon that requires them stopped, so that calls made while draining still
 * reach their services.
 *
 * @since 1.0.0
 */
public val Clients: Addon<ClientsBuilder, ClientsConfiguration, ServiceClients> =
    createAddon(id = "com.davils.kortex.clients", configuration = ::ClientsBuilder) {
        val settings = configuration
        val repeats = Repeats()
        extend(EventLogs, EventLog(ClientEvent.TOPIC) { event -> log(event, repeats) })
        val extensions = serviceExtensions()
        stop { instance -> instance.close() }
        start {
            repeats.attach(timeSource)
            val baseline = ClientsModel(ejectionFailures = settings.ejectionFailures, ejection = settings.ejection)
            val tuned = tunable(
                definition = ClientsSection.definition,
                baseline = baseline,
                sources = extensions.get().tuningSources,
                scope = scope,
                isApplicable = ::isTunable,
            )
            ServiceClients(configuration = settings, context = this, tuned = tuned)
        }
    }

internal fun isTunable(model: ClientsModel): Boolean {
    val isAllowed = model.ejectionFailures in 1..ClientsBuilder.MAX_FAILURES &&
        model.ejection.isPositive() &&
        model.ejection <= ClientsBuilder.MAX_EJECTION
    return isAllowed && model == ClientsModel(ejectionFailures = model.ejectionFailures, ejection = model.ejection)
}
