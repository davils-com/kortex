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

package com.davils.kortex.server

import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.server.internal.listener.ServerRuntime
import kotlin.time.Duration.Companion.seconds

private const val DRAIN_TASK: String = "server.drain"
private const val DRAIN_MARGIN_SECONDS: Int = 2

/**
 * The listeners of a service: a public listener on Netty with TLS 1.3 of krypt and h2 or http/1.1 by ALPN, and a
 * listener on the IPC of Konnect. Each listener is an application of Ktor of its own with kapi installed, serving the
 * routes every plugin contributed under [Routes] for its [Exposure].
 *
 * The listeners are bound once every plugin of the service started, so the first request finds every route. When
 * the shutdown drains, new calls are refused with 503 and `Retry-After`, the calls that already arrived get
 * [ServerConfiguration.drainTimeout] to finish, and then the listeners stop. A listener that cannot bind fails the
 * start of the service. The shutdown of the service must grant the drain timeout in its grace period.
 *
 * The engine of Ktor runs on the event loops of Netty, which the listener starts and stops; Ktor registers a hook of
 * the process while a listener runs, which stops it when the process ends and is removed when the listener stops.
 *
 * @since 1.0.0
 */
public val Server: Plugin<ServerBuilder, ServerConfiguration, Listeners> =
    createPlugin(name = "server", configuration = ::ServerBuilder) {
        val routes = collect(Routes)
        val authorizers = collect(MeshAuthorizers)
        val runtime = ServerRuntime(configuration)
        val drainTimeout = configuration.drainTimeout
        shutdown {
            drain {
                task(DRAIN_TASK) {
                    timeout = drainTimeout + DRAIN_MARGIN_SECONDS.seconds
                    action { runtime.drain(minOf(a = drainTimeout, b = remaining)) }
                }
            }
        }
        start {
            runtime.attach(scope)
            runtime.listeners
        }
        started { runtime.bind(pipeline = this, routes = routes.all(), authorizers = authorizers.all()) }
    }
