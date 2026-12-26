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

package com.davils.kortex.addon.postgres

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.postgres.internal.PostgresRuntime
import com.davils.kortex.addon.postgres.internal.log
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs

private const val ID: String = "com.davils.kortex.postgres"
private const val LABEL: String = "postgres"
private val names: Regex = Regex("[a-z]([a-z0-9-]{0,30}[a-z0-9])?")

/**
 * The database of a service on kostgres; its instance is [PostgresSession].
 *
 * When the service starts, the addon connects over TLS that verifies the server, runs or checks the migrations and
 * opens what is switched on: the notifications, the outbox, Exposed and the coordination of the instances. When it
 * stops, the relay and the notifications end first, then the transactions that still run get
 * [PostgresBuilder.drainTimeout] to finish.
 *
 * - **Security.** The connections use TLS with the anchors of the configuration, never the trust store of the JDK, and
 *   a server whose certificate does not name it is refused. A password reaches the server only through SCRAM. Plain
 *   text has to be switched on, and the profile `production` of `launch` refuses it.
 * - **Rotation.** With [PostgresSection] the certificates and a password from a file are read again while the service
 *   runs. New connections use them at once, the others are replaced as they become free.
 * - **Migrations.** The scripts of a mount are read through the addon `FileSystem`. They run as the owner of the
 *   schema when [PostgresBuilder.owner] names one, so that the service itself needs no right to change it.
 * - **Outbox.** A message is written in the transaction that changes the data and published at least once afterwards,
 *   in the order of its key. A consumer that must not repeat its work remembers the messages with
 *   [inbox][com.davils.kostgres.outbox.Outbox.inbox].
 * - **Coordination.** The database elects leaders and keeps claims and records for the instances of the service, with a
 *   fence that is checked in the transaction of every write. It relies on the clock of the primary and on synchronous
 *   standbys: a failover to an asynchronous one can forget the last lease, so the start is refused with one unless
 *   [CoordinationBuilder.isAsynchronousAllowed] says otherwise. Restoring a backup also takes the fences back; stop the
 *   service first. In a mesh the agent brings the coordination instead.
 *
 * A second database is an addon of its own, [postgres].
 *
 * @since 1.0.0
 */
public val Postgres: Addon<PostgresBuilder, PostgresConfiguration, PostgresSession> = addonOf(id = ID, label = LABEL)

/**
 * Returns the addon for a further database of a service, next to [Postgres] and independent of it, with its section
 * [postgresSection]. Keep it in a top-level value: the addon is found with it again.
 *
 * ```kotlin
 * val Reporting = postgres("reporting")
 * ```
 *
 * @param name the name of the database: a lower-case letter, then at most 31 lower-case letters, digits and hyphens.
 * @return the addon `com.davils.kortex.postgres.<name>`, `postgres-<name>` in the health and the telemetry.
 * @throws IllegalArgumentException if [name] breaks its rule.
 * @since 1.0.0
 */
public fun postgres(name: String): Addon<PostgresBuilder, PostgresConfiguration, PostgresSession> {
    require(isDatabaseName(name)) { "The name of a database is a lower-case letter, then letters, digits and hyphens" }
    return addonOf(id = "$ID.$name", label = "$LABEL-$name")
}

internal fun isDatabaseName(name: String): Boolean = names.matches(name)

private fun addonOf(id: String, label: String): Addon<PostgresBuilder, PostgresConfiguration, PostgresSession> =
    createAddon(id = id, configuration = { PostgresBuilder(label) }) {
        val settings = configuration
        val mounts = listOfNotNull(settings.migrations).mapNotNull(MigrationsConfiguration::mount)
        val files = mounts.map { requires(FileSystem) }
        val extensible = settings.outbox.takeIf { label == LABEL }
        val publishers = extensible?.let { declare(OutboxPublishers) }
        val runtime = PostgresRuntime(settings = settings, label = label)
        extend(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = runtime.health, impact = settings.impact),
        )
        extend(EventLogs, EventLog(runtime.topic) { event -> log(event) })
        runtime.coordination?.let { coordination -> extend(Coordinations, coordination) }
        stop { _ -> runtime.close(this) }
        started {
            runtime.announced.follow(this)
            runtime.relay(this, publishers)
        }
        start { explained { runtime.open(context = this, files = files.firstOrNull()?.get()) } }
    }
