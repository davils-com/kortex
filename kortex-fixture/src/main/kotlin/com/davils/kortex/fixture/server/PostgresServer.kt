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

import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName

public class PostgresServer {
    private val container: GenericContainer<*> = GenericContainer(DockerImageName.parse(IMAGE))

    public val host: String get() = container.host

    public val port: Int get() = container.getMappedPort(PORT)

    init {
        container.withExposedPorts(PORT)
        container.withEnv("POSTGRES_USER", USER)
        container.withEnv("POSTGRES_PASSWORD", PASSWORD)
        container.withEnv("POSTGRES_DB", DATABASE)
        container.withEnv("POSTGRES_INITDB_ARGS", "--auth-host=scram-sha-256")
        container.waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*", 2))
        container.start()
    }

    public companion object {
        public const val USER: String = "kortex"
        public const val PASSWORD: String = "kortex-test-secret"
        public const val DATABASE: String = "kortex"
        private const val PORT: Int = 5432
        private const val IMAGE: String =
            "postgres:18.6-trixie@sha256:e3d24f6906d0760bf4da0dae872415391ededefad23fd471c47dc53b0ddf3c42"

        public val shared: PostgresServer by lazy { PostgresServer() }
    }
}
