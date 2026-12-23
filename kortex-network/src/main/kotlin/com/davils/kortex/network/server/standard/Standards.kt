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

package com.davils.kortex.network.server.standard

import com.davils.kaddon.core.HostBuilder
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.ServerBuilder

/**
 * Installs the listeners of [Server] together with the standard addons every service carries, [Health], [Info] and
 * [Metrics], in their default configurations. A service that needs another configuration of a standard addon
 * installs the addons one by one instead.
 *
 * @param configure the description of the listeners.
 * @throws IllegalStateException when the builder was already evaluated.
 * @since 1.0.0
 */
public fun HostBuilder.server(configure: ServerBuilder.() -> Unit) {
    install(Server, configure = configure)
    install(Health)
    install(Info)
    install(Metrics)
}
