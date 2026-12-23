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

package com.davils.kortex.controlplane.fixture

import com.davils.konnect.core.port.Port
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.testing.withTestService

internal suspend fun <R> TestPki.withCaller(service: String, port: Int, block: suspend (ServiceClients) -> R): R {
    val tls = meshClient(service = service, peer = CONTROL_PLANE)
    return withTestService(name = service, configure = {
        kaddon {
            install(Clients) {
                this.tls = tls
                target(CONTROL_PLANE) { mesh(host = LOOPBACK, port = Port(port)) }
            }
        }
    }) { tested -> block(checkNotNull(tested.addon(Clients))) }
}
