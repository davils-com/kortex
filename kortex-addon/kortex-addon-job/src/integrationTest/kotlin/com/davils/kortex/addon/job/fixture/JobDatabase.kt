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

package com.davils.kortex.addon.job.fixture

import com.davils.kaddon.core.HostBuilder
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.Postgres
import com.davils.kortex.addon.postgres.PostgresBuilder
import com.davils.kortex.addon.postgres.PostgresCredentialsModel
import com.davils.kortex.addon.postgres.PostgresEndpointModel
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.addon.postgres.PostgresSection
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.server.PostgresAccount
import com.davils.kortex.fixture.server.PostgresServer

internal class JobDatabase(private val server: PostgresServer) {
    private val account: PostgresAccount = server.database()
    private val materials: MemoryMaterials = MemoryMaterials()
    private val owner: PostgresCredentialsModel =
        PostgresCredentialsModel(user = account.owner, passwordFile = PHRASE)
    private val service: PostgresCredentialsModel =
        PostgresCredentialsModel(user = account.user, passwordFile = PHRASE)

    init {
        materials.anchor(ANCHOR, server.pki.anchor)
        materials.secret(name = PHRASE, text = account.phrase)
    }

    suspend fun asService(): HostBuilder.() -> Unit = installing(prepared(credentials = service, owner = owner))

    suspend fun asOwner(): HostBuilder.() -> Unit = installing(prepared(credentials = owner, owner = null))

    fun lockOut() {
        server.execute("alter role ${account.user} nologin")
        val sessions = "select pg_terminate_backend(pid) from pg_stat_activity where usename = '${account.user}'"
        server.execute(sessions)
    }

    fun letIn() {
        server.execute("alter role ${account.user} login")
    }

    private fun installing(prepared: Configured<PostgresBuilder>): HostBuilder.() -> Unit = {
        install(Postgres) {
            prepared.applyTo(this)
            migrations { mode = MigrationMode.Migrate }
            coordination()
        }
    }

    private suspend fun prepared(
        credentials: PostgresCredentialsModel,
        owner: PostgresCredentialsModel?,
    ): Configured<PostgresBuilder> {
        val model = PostgresModel(
            applicationName = "kortex",
            endpoint = PostgresEndpointModel(port = server.port, database = account.database),
            credentials = credentials,
            owner = owner,
            tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
        )
        return when (val outcome = PostgresSection.prepare(model, materials.materials())) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> error("The section was refused: ${outcome.failure}")
        }
    }

    private companion object {
        private const val ANCHOR: String = "postgres/ca.crt"
        private const val PHRASE: String = "postgres/phrase"
    }
}
