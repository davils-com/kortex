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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.application
import com.davils.kortex.addon.postgres.internal.between
import com.davils.kortex.addon.postgres.internal.checked
import com.davils.kortex.addon.postgres.internal.fitting
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kostgres.core.Profile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The section `postgres` of the configuration of a service, turned into the configuration of [Postgres] by
 * [PostgresSection].
 *
 * ```yaml
 * postgres:
 *   applicationName: orders
 *   endpoint: { host: db.internal, database: orders }
 *   credentials: { user: orders, passwordFile: postgres/password }
 *   tls: { anchors: [postgres/ca.crt] }
 *   migrations: { mode: Migrate, mount: migrations }
 *   outbox: { enabled: true }
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property applicationName the name the server shows for the connections of the service.
 * @property endpoint where the database is.
 * @property credentials the role of the service.
 * @property owner the role that owns the schema and runs the migrations, or `null` when the role of the service does.
 * @property tls the material of the connections: the anchors that vouch for the server and, for a login with a
 * certificate, the identity.
 * @property handshake how the TLS handshake goes.
 * @property isPlaintext whether the connections go without TLS, which the profile `production` refuses.
 * @property profile whether the service reaches the server directly or through a pooler in transaction mode, such as
 * PgBouncer.
 * @property pool the pool of connections.
 * @property connection the connections.
 * @property transactions the defaults of the transactions.
 * @property replicas the replicas that serve reads.
 * @property tenancy how the tenants are kept apart.
 * @property telemetry what is told about the statements.
 * @property migrations the migrations.
 * @property notifications the notifications.
 * @property outbox the transactional outbox.
 * @property exposed the queries with Exposed.
 * @property coordination the coordination of the instances.
 * @property rotationInterval how often the certificates and the password are read again, from 1 second to 24 hours.
 * @property isConnectedOnStart whether the service only starts once it reached the database.
 * @property drainTimeout how long the connections in use get to finish when the service stops, up to 5 minutes.
 * @since 1.0.0
 */
@Serializable
public class PostgresModel(
    public val applicationName: String = "",
    public val endpoint: PostgresEndpointModel = PostgresEndpointModel(),
    public val credentials: PostgresCredentialsModel = PostgresCredentialsModel(),
    public val owner: PostgresCredentialsModel? = null,
    public val tls: TlsMaterial = TlsMaterial(),
    public val handshake: PostgresHandshakeModel = PostgresHandshakeModel(),
    @SerialName("plaintext")
    public val isPlaintext: Boolean = false,
    public val profile: Profile = Profile.Direct,
    public val pool: PostgresPoolModel = PostgresPoolModel(),
    public val connection: PostgresConnectionModel = PostgresConnectionModel(),
    public val transactions: PostgresTransactionModel = PostgresTransactionModel(),
    public val replicas: PostgresReplicaModel = PostgresReplicaModel(),
    public val tenancy: PostgresTenancyModel = PostgresTenancyModel(),
    public val telemetry: PostgresTelemetryModel = PostgresTelemetryModel(),
    public val migrations: PostgresMigrationModel = PostgresMigrationModel(),
    public val notifications: PostgresNotificationModel = PostgresNotificationModel(),
    public val outbox: PostgresOutboxModel = PostgresOutboxModel(),
    public val exposed: PostgresExposedModel = PostgresExposedModel(),
    public val coordination: PostgresCoordinationModel = PostgresCoordinationModel(),
    @Serializable(with = DurationText::class)
    public val rotationInterval: Duration = TlsRotation.DEFAULT_INTERVAL,
    @SerialName("connectOnStart")
    public val isConnectedOnStart: Boolean = true,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = PostgresBuilder.DEFAULT_DRAIN_TIMEOUT,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            applicationName,
            endpoint,
            credentials,
            owner,
            tls,
            handshake,
            isPlaintext,
            profile,
            pool,
            connection,
            transactions,
            replicas,
            tenancy,
            telemetry,
            migrations,
            notifications,
            outbox,
            exposed,
            coordination,
            rotationInterval,
            isConnectedOnStart,
            drainTimeout,
        )

    /**
     * Requires every value of the section to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        application(::applicationName, applicationName)
        checked(::endpoint, endpoint)
        checked(::credentials, credentials)
        owner?.let { part -> checked(::owner, part) }
        checked(::handshake, handshake)
        checked(::pool, pool)
        checked(::connection, connection)
        checked(::transactions, transactions)
        checked(::replicas, replicas)
        checked(::tenancy, tenancy)
        checked(::telemetry, telemetry)
        checked(::migrations, migrations)
        checked(::notifications, notifications)
        checked(::outbox, outbox)
        checked(::exposed, exposed)
        checked(::coordination, coordination)
        between(
            property = ::rotationInterval,
            duration = rotationInterval,
            range = TlsRotation.MINIMUM_INTERVAL..TlsRotation.MAXIMUM_INTERVAL,
        )
        between(
            property = ::drainTimeout,
            duration = drainTimeout,
            range = Duration.ZERO..PostgresBuilder.MAX_DRAIN_TIMEOUT,
        )
        fitting(this@PostgresModel)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section, never a secret.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String = "PostgresModel(applicationName=${shown(applicationName)}, endpoint=$endpoint, " +
        "credentials=$credentials, owner=${owner ?: "none"}, tls=$tls, handshake=$handshake, " +
        "isPlaintext=$isPlaintext, profile=$profile, pool=$pool, connection=$connection, " +
        "transactions=$transactions, replicas=$replicas, tenancy=$tenancy, telemetry=$telemetry, " +
        "migrations=$migrations, notifications=$notifications, outbox=$outbox, exposed=$exposed, " +
        "coordination=$coordination, rotationInterval=$rotationInterval, " +
        "isConnectedOnStart=$isConnectedOnStart, drainTimeout=$drainTimeout)"
}
