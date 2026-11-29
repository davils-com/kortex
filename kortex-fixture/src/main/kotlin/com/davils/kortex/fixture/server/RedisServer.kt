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

package com.davils.kortex.fixture.server

import com.davils.konnect.core.port.Port
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName

public class RedisServer {
    private val container: GenericContainer<*> = GenericContainer(DockerImageName.parse(IMAGE))

    public val host: String get() = container.host

    public val port: Port get() = Port(container.getMappedPort(PORT))

    init {
        container.withExposedPorts(PORT)
        container.withCommand("redis-server", "--port", PORT.toString())
        container.waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1))
        container.start()
    }

    public companion object {
        private const val PORT: Int = 6379
        private const val IMAGE: String =
            "redis:8.10.3-trixie@sha256:f245f4c83b84a9e9a0588da1c9456e579455310f0945d5db52cd2ba27f2000cc"

        public val shared: RedisServer by lazy { RedisServer() }
    }
}
