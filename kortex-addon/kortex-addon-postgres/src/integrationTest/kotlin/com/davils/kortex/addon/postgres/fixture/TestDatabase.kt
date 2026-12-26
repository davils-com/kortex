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

package com.davils.kortex.addon.postgres.fixture

import com.davils.kaddon.core.HostBuilder
import com.davils.kore.core.outcome.Outcome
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

internal class TestDatabase(val server: PostgresServer) {
    val account: PostgresAccount = server.database()
    val materials: MemoryMaterials = MemoryMaterials()
    val endpoint: PostgresEndpointModel = PostgresEndpointModel(port = server.port, database = account.database)
    val tls: TlsMaterial = TlsMaterial(anchorNames = listOf(ANCHOR))
    val service: PostgresCredentialsModel = PostgresCredentialsModel(user = account.user, passwordFile = SERVICE)
    val owner: PostgresCredentialsModel = PostgresCredentialsModel(user = account.owner, passwordFile = OWNER)

    init {
        materials.anchor(ANCHOR, server.pki.anchor)
        materials.secret(name = SERVICE, text = account.phrase)
        materials.secret(name = OWNER, text = account.phrase)
    }

    fun model(): PostgresModel = PostgresModel(
        applicationName = "kortex",
        endpoint = endpoint,
        credentials = service,
        owner = owner,
        tls = tls,
    )

    suspend fun prepared(model: PostgresModel): Configured<PostgresBuilder> =
        when (val outcome = PostgresSection.prepare(model, materials.materials())) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> error("The section was refused: ${outcome.failure}")
        }

    fun install(host: HostBuilder, prepared: Configured<PostgresBuilder>, configure: PostgresBuilder.() -> Unit = {}) {
        host.install(Postgres) {
            prepared.applyTo(this)
            configure()
        }
    }

    companion object {
        const val ANCHOR: String = "postgres/ca.crt"
        const val SERVICE: String = "postgres/service"
        const val OWNER: String = "postgres/owner"
    }
}
