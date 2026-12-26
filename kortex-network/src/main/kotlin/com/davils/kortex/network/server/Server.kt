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

package com.davils.kortex.network.server

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.extension.Extensions
import com.davils.kapi.runtime.server.telemetry.ServerTopics
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.network.internal.Repeats
import com.davils.kortex.network.server.internal.admission.admissionHealth
import com.davils.kortex.network.server.internal.admission.log
import com.davils.kortex.network.server.internal.failure.log
import com.davils.kortex.network.server.internal.listener.Contributed
import com.davils.kortex.network.server.internal.listener.ServerRuntime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DRAIN_TASK: String = "server.drain"
private const val DRAIN_MARGIN_SECONDS: Int = 2
private const val ADMISSION_INDICATOR: String = "server_admission"

/**
 * The listeners of a service: a public listener on Netty with TLS 1.3 of krypt and h2 or http/1.1 by ALPN, and a
 * listener on the IPC of Konnect. Each listener is an application of Ktor of its own with kapi installed, serving the
 * routes every addon brought through [Routes] for its [Exposure]. The credentials an operation demands are checked by
 * the authorizers of [CallAuthorizers].
 *
 * The listeners are bound once every addon of the service started, so the first request finds every route. When
 * the shutdown drains, new calls are refused with 503 and `Retry-After`, the calls that already arrived get
 * [ServerConfiguration.drainTimeout] to finish, and then the listeners stop. A listener that cannot bind fails the
 * start of the service. The shutdown of the service must grant the drain timeout in its grace period.
 *
 * Every listener admits calls by its [Admission] before their body is read and refuses the rest with 503,
 * `kortex-rejection: overload` and a `Retry-After` of one to three seconds, or with 504 and `kortex-rejection:
 * deadline` when the deadline of a call is shorter than its operation usually takes. The server reports
 * [ServerEvent]s on [ServerEvent.TOPIC], counts refusals in `kortex.server.admission.rejected` and contributes the
 * readiness indicator `server_admission`, degraded while a listener has refused `critical` calls for thirty seconds
 * and never down, so that an overloaded fleet is not taken out of service as a whole.
 *
 * The engine of Ktor runs on the event loops of Netty, which the listener starts and stops; Ktor registers a hook of
 * the process while a listener runs, which stops it when the process ends and is removed when the listener stops.
 *
 * @since 1.0.0
 */
public val Server: Addon<ServerBuilder, ServerConfiguration, Listeners> =
    createAddon(id = "com.davils.kortex.server", configuration = ::ServerBuilder) {
        val routes = declare(Routes)
        val authorizers = declare(MeshAuthorizers)
        val guards = declare(OperationGuards)
        val credentials = declare(CallAuthorizers)
        val runtime = ServerRuntime(configuration)
        val drainTimeout = configuration.drainTimeout
        val overload = HealthIndicator { admissionHealth(runtime.isOverloaded) }
        val indicator = IndicatorContribution(
            name = ADMISSION_INDICATOR,
            indicator = overload,
            impact = Impact.Degrading,
        )
        extend(HealthIndicators, indicator)
        val repeats = Repeats()
        extend(EventLogs, EventLog(ServerEvent.TOPIC) { event -> log(event, repeats) })
        extend(EventLogs, EventLog(ServerTopics.EVENTS) { event -> log(event, repeats) })
        shutdown {
            drain {
                task(DRAIN_TASK) {
                    timeout = drainTimeout + DRAIN_MARGIN_SECONDS.seconds
                    action { runtime.drain(minOf(a = drainTimeout, b = remaining)) }
                }
            }
        }
        stop { runtime.drain(Duration.ZERO) }
        start {
            repeats.attach(timeSource)
            runtime.attach(scope)
            runtime.listeners
        }
        started {
            val contributed = Contributed(
                routes = routes.contributed(),
                authorizers = authorizers.contributed(),
                guards = guards.contributed(),
                credentials = credentials.contributed(),
            )
            runtime.bind(this, contributed)
        }
    }

private fun <T : Any> Extensions<T>.contributed(): List<T> = values.value.map { extension -> extension.value }
