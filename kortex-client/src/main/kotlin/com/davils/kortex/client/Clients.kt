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

package com.davils.kortex.client

import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.core.tuning.tunable

private const val CLOSE_TASK: String = "clients.close"

/**
 * The clients a service calls the other services with: on the mesh with mutual TLS of krypt and on the same host
 * over the IPC of Konnect, spread across the instances of each service, with the resilience of kapi and the trace and
 * the deadline of the calling coroutine sent along.
 *
 * The instance is [ServiceClients]. The endpoints come from the targets of the configuration and from its
 * [Discovery]; nothing is read from the environment or the file system. The clients are closed in the release phase
 * of the shutdown, after the listeners drained, so that calls made while draining still reach their services.
 *
 * @since 1.0.0
 */
public val Clients: Plugin<ClientsBuilder, ClientsConfiguration, ServiceClients> =
    createPlugin(name = "clients", configuration = ::ClientsBuilder) {
        val settings = configuration
        val sources = collect(TuningSources)
        shutdown { instance ->
            release {
                task(CLOSE_TASK) { action { instance.close() } }
            }
        }
        start {
            val baseline = ClientsModel(ejectionFailures = settings.ejectionFailures, ejection = settings.ejection)
            val tuned = tunable(
                definition = ClientsSection.definition,
                baseline = baseline,
                sources = sources.all(),
                scope = scope,
            )
            ServiceClients(configuration = settings, pipeline = this, tuned = tuned)
        }
    }
