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

package com.davils.kortex.addon.postgres

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.validation.Validatable
import com.davils.kortex.addon.postgres.internal.Ownership
import com.davils.kortex.addon.postgres.internal.PostgresSteps
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.pool.PoolBuilder
import com.davils.kostgres.core.tenancy.TenancyBuilder
import com.davils.kostgres.exposed.ExposedBuilder
import com.davils.kostgres.notification.NotifierBuilder
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes a database of a service.
 *
 * ```kotlin
 * install(Postgres, settings[PostgresSection]) {
 *     outbox { publisher = Publisher { delivery -> broker.send(delivery.message) } }
 * }
 * ```
 *
 * Not thread-safe: a description is written in one place.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class PostgresBuilder internal constructor(private val label: String) :
    ValidatingBuilder<PostgresConfiguration>() {
    private val databases: MutableList<DatabaseBuilder.() -> Unit> = mutableListOf()
    private val pools: MutableList<PoolBuilder.() -> Unit> = mutableListOf()
    private val tenancies: MutableList<TenancyBuilder.() -> Unit> = mutableListOf()
    private val migrations: MutableList<MigrationsBuilder.() -> Unit> = mutableListOf()
    private val notifiers: MutableList<NotifierBuilder.() -> Unit> = mutableListOf()
    private val outboxes: MutableList<PostgresOutboxBuilder.() -> Unit> = mutableListOf()
    private val queries: MutableList<ExposedBuilder.() -> Unit> = mutableListOf()
    private val coordinations: MutableList<CoordinationBuilder.() -> Unit> = mutableListOf()
    private var ownership: Ownership? = null

    override val subject: String get() = label

    /**
     * Whether the service only starts once it reached the database; `true` by default. Otherwise it is down until then
     * and tries in the background. Migrations and the coordination reach the database in any case.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isConnectedOnStart: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the connections in use get to finish when the service stops, up to [MAX_DRAIN_TIMEOUT];
     * [DEFAULT_DRAIN_TIMEOUT] by default. The time the host grants the stop of an addon limits it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var drainTimeout: Duration = DEFAULT_DRAIN_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator; `postgres` by default, and `postgres_reporting` for an addon named `reporting`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = label.replace(oldChar = '-', newChar = '_')
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What an unreachable database means for the health of the service; [Impact.Critical] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Critical
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the certificates are read again while the service runs, or `null`, the default, for never; [PostgresSection]
     * sets it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var rotation: TlsRotation? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the text of a statement joins its span, with placeholders for its parameters; `false` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isStatementTraced: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a failure keeps the message of the server, which can quote data; `false` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isDiagnosed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * From which duration a transaction is reported as slow, or `null`, the default, for never.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var slowTransaction: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes the connections: the endpoint, the credentials, TLS, the replicas, the timeouts, the transactions and
     * the resilience. A block of it, such as `endpoint { }`, is declared once in all. The addon itself declares `name`,
     * `pool { }`, `tenancy { }` and `telemetry { }`; the builder of the addon has their values.
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun database(block: DatabaseBuilder.() -> Unit) {
        checkOpen()
        databases += block
    }

    /**
     * Describes the pool of connections of the application. The coordination and the relay of the outbox have a small
     * one of their own, so that a busy application never costs an instance its lease.
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun pool(block: PoolBuilder.() -> Unit) {
        checkOpen()
        pools += block
    }

    /**
     * Describes how the tenants are kept apart. It holds for the transactions of the application; the outbox and the
     * coordination belong to no tenant.
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun tenancy(block: TenancyBuilder.() -> Unit) {
        checkOpen()
        tenancies += block
    }

    /**
     * Runs every migration as the owner of the schema instead of the role of the service, so that the service needs no
     * right to change it.
     *
     * @param credentials the credentials of the owner.
     * @param grantee the role of the service, which gets the rights to use the tables of the outbox and the
     * coordination; each start with [MigrationMode.Migrate] grants them again.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun owner(credentials: CredentialsProvider, grantee: Identifier) {
        checkOpen()
        ownership = Ownership(credentials = credentials, grantee = grantee)
    }

    /**
     * Describes the migrations; without it nothing is migrated or checked.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun migrations(block: MigrationsBuilder.() -> Unit) {
        checkOpen()
        migrations += block
    }

    /**
     * Switches the notifications with `LISTEN` and `NOTIFY` on, [PostgresSession.notifier].
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun notifications(block: NotifierBuilder.() -> Unit = {}) {
        checkOpen()
        notifiers += block
    }

    /**
     * Switches the transactional outbox on, [PostgresSession.outbox].
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun outbox(block: PostgresOutboxBuilder.() -> Unit = {}) {
        checkOpen()
        outboxes += block
    }

    /**
     * Switches the queries with Exposed on, [PostgresSession.exposed].
     *
     * @param block the description, as kostgres takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun exposed(block: ExposedBuilder.() -> Unit = {}) {
        checkOpen()
        queries += block
    }

    /**
     * Lets the database coordinate the instances of the service: the addon contributes its
     * [Coordination][com.davils.kortex.core.coordination.Coordination]. A service has one, so this cannot stand next to
     * the agent of a mesh.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun coordination(block: CoordinationBuilder.() -> Unit = {}) {
        checkOpen()
        coordinations += block
    }

    override fun assemble(): PostgresConfiguration = PostgresConfiguration(
        label = label,
        steps = PostgresSteps(
            databases = databases,
            pools = pools,
            tenancies = tenancies,
            notifiers = notifiers,
            queries = queries,
            ownership = ownership,
        ),
        migrations = described(migrations, MigrationsBuilder(), PostgresConfiguration::migrations),
        outbox = described(outboxes, PostgresOutboxBuilder(), PostgresConfiguration::outbox),
        coordination = described(coordinations, CoordinationBuilder(), PostgresConfiguration::coordination),
        builder = this,
    )

    private fun <D : Validatable, B : ValidatingBuilder<D>> described(
        steps: List<B.() -> Unit>,
        builder: B,
        property: KProperty<*>,
    ): D? {
        if (steps.isEmpty()) return null
        return nested(builder, property) { steps.forEach { step -> step() } }
    }

    /**
     * The defaults and limits of the addon.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long the connections in use get to finish unless another time is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_DRAIN_TIMEOUT: Duration = 5.seconds

        /**
         * The longest time the connections in use get to finish.
         *
         * @since 1.0.0
         */
        public val MAX_DRAIN_TIMEOUT: Duration = 5.minutes
    }
}
