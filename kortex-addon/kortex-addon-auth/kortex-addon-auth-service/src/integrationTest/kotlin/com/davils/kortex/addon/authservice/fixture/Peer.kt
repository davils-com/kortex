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

package com.davils.kortex.addon.authservice.fixture

import com.davils.konnect.core.port.Port
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.client.Clients
import com.davils.kortex.testing.withTestService
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType

internal class Peer private constructor(private val client: HttpClient) {
    suspend fun get(path: String, vararg asked: Pair<String, String>): Answer {
        val response = client.get("$ROOT$path") { asked.forEach { (name, value) -> parameter(name, value) } }
        return Answer.of(response)
    }

    suspend fun send(method: HttpMethod, path: String, body: String): Answer {
        val response = client.request("$ROOT$path") {
            this.method = method
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        return Answer.of(response)
    }

    companion object {
        private const val ROOT: String = "https://${AuthService.NAME}/auth-agents/"

        suspend fun of(name: String, pki: TestPki, auth: AuthService, block: suspend (Peer) -> Unit) {
            val calling = Agent.callerOf(pki, name)
            withTestService(name = name, configure = {
                kaddon {
                    install(Clients) {
                        tls = calling
                        target(AuthService.NAME) { mesh(host = "127.0.0.1", port = Port(auth.meshPort)) }
                    }
                }
            }) { service ->
                val clients = checkNotNull(service.addon(Clients))
                block(Peer(clients.http(AuthService.NAME)))
            }
        }
    }
}
