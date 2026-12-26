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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.postgres.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.postgres.PostgresConfiguration
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.pool.PoolBuilder
import com.davils.kostgres.core.postgres
import com.davils.kostgres.core.tenancy.TenancyBuilder
import kotlinx.coroutines.withContext

internal const val SYSTEM: String = "-system"
private const val OWNER: String = "-owner"
private const val SYSTEM_CONNECTIONS: Int = 4

internal class Databases(
    private val settings: PostgresConfiguration,
    private val label: String,
    private val context: AddonContext,
) : AutoCloseable {
    private val systemPool: PoolBuilder.() -> Unit = {
        maxSize = SYSTEM_CONNECTIONS
        minIdle = 1
    }

    private val ownerPool: PoolBuilder.() -> Unit = { maxSize = 1 }

    val application: Database =
        databaseOf(name = label, pools = settings.steps.pools, tenancies = settings.steps.tenancies)

    val system: Database? = systemOf()

    val all: List<Database> = listOfNotNull(application, system)

    init {
        val contexts = listOfNotNull(application.configuration.tls.context)
        val isSystemTrusted = contexts.any { found -> found.configuration.trust.isSystemIncluded }
        if (isSystemTrusted) {
            close()
            throw StartRefusedException("The TLS context of the database trusts the store of the JDK, name its anchors")
        }
    }

    suspend fun asOwner(ownership: Ownership, block: suspend (Database) -> Unit) {
        withContext(context.dispatcher) {
            val owned = databaseOf(
                name = label + OWNER,
                pools = listOf(ownerPool),
                tenancies = emptyList(),
                credentials = ownership.credentials,
            )
            owned.use { database -> block(database) }
        }
    }

    suspend fun shut(also: AutoCloseable? = null) {
        withContext(context.dispatcher) {
            also?.close()
            close()
        }
    }

    override fun close() {
        all.forEach(Database::close)
    }

    private fun systemOf(): Database? {
        val isNeeded = listOfNotNull(settings.outbox, settings.coordination).isNotEmpty()
        if (!isNeeded) return null
        return databaseOf(name = label + SYSTEM, pools = listOf(systemPool), tenancies = emptyList())
    }

    private fun databaseOf(
        name: String,
        pools: List<PoolBuilder.() -> Unit>,
        tenancies: List<TenancyBuilder.() -> Unit>,
        credentials: CredentialsProvider? = null,
    ): Database = postgres(scope = context.scope, dispatcher = context.dispatcher) {
        this.name = name
        logger = context.logger
        failures = context.failures
        pool { pools.forEach { step -> step() } }
        tenancy { tenancies.forEach { step -> step() } }
        observed()
        settings.steps.databases.forEach { step -> step() }
        this.credentials = credentials ?: this.credentials
    }

    private fun DatabaseBuilder.observed() {
        telemetry {
            meters = context.meters
            tracer = context.tracer
            events = context.events
            clock = context.clock
            timeSource = context.timeSource
            isStatementTraced = settings.isStatementTraced
            isDiagnosticsEnabled = settings.isDiagnosed
            slowTransaction = settings.slowTransaction
        }
    }
}
