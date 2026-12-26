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

import com.davils.kaddon.core.HostBuilder
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.store.AuthSchema
import com.davils.kortex.addon.postgres.Postgres
import com.davils.kortex.addon.postgres.PostgresCredentialsModel
import com.davils.kortex.addon.postgres.PostgresEndpointModel
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.addon.postgres.PostgresSection
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.server.PostgresAccount
import com.davils.kortex.fixture.server.PostgresServer
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.Database

internal class AuthDatabase(private val server: PostgresServer) {
    private val account: PostgresAccount = server.database()
    val user: String get() = account.user
    val materials: MemoryMaterials = MemoryMaterials()
    private val model: PostgresModel = PostgresModel(
        applicationName = "auth",
        endpoint = PostgresEndpointModel(port = server.port, database = account.database),
        credentials = PostgresCredentialsModel(user = account.user, passwordFile = PHRASE),
        owner = PostgresCredentialsModel(user = account.owner, passwordFile = PHRASE),
        tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
    )

    init {
        materials.anchor(ANCHOR, server.pki.anchor)
        materials.secret(name = PHRASE, text = account.phrase)
    }

    fun execute(statement: String) {
        val _ = server.execute(statement, account.database)
    }

    fun revoke(table: String) {
        execute("revoke all on kortex_auth.$table from $user")
    }

    suspend fun migrated(block: suspend (Database) -> Unit) {
        val installing = installing()
        withTestService(configure = { kaddon { installing() } }) { service ->
            val session = checkNotNull(service.addon(Postgres))
            session.migrate(AuthSchema.part)
            block(session.database)
        }
    }

    suspend fun installing(): HostBuilder.() -> Unit {
        val prepared = when (val outcome = PostgresSection.prepare(model, materials.materials())) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> error("The section was refused: ${outcome.failure}")
        }
        return { install(Postgres) { prepared.applyTo(this) } }
    }

    private companion object {
        private const val ANCHOR: String = "postgres/ca.crt"
        private const val PHRASE: String = "postgres/phrase"
    }
}
