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

import com.davils.konfig.core.secret.Secret
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.PostgresConnectionModel
import com.davils.kortex.addon.postgres.PostgresCoordinationModel
import com.davils.kortex.addon.postgres.PostgresCredentialsModel
import com.davils.kortex.addon.postgres.PostgresEndpointModel
import com.davils.kortex.addon.postgres.PostgresExposedModel
import com.davils.kortex.addon.postgres.PostgresHandshakeModel
import com.davils.kortex.addon.postgres.PostgresMigrationModel
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.addon.postgres.PostgresNotificationModel
import com.davils.kortex.addon.postgres.PostgresOutboxModel
import com.davils.kortex.addon.postgres.PostgresPoolModel
import com.davils.kortex.addon.postgres.PostgresReplicaModel
import com.davils.kortex.addon.postgres.PostgresTelemetryModel
import com.davils.kortex.addon.postgres.PostgresTenancyModel
import com.davils.kortex.addon.postgres.PostgresTransactionModel
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tls.ChannelBinding
import com.davils.kostgres.core.tls.TlsNegotiation
import com.davils.kostgres.core.transaction.Isolation
import kotlin.time.Duration.Companion.milliseconds

internal object DistinctModels {
    private const val TEXT: String = "distinct"
    private const val REDACTED: String = "****"
    private const val COUNT: Int = 77

    val postgresConnectionModel: PostgresConnectionModel = PostgresConnectionModel(
        connectTimeout = COUNT.milliseconds,
        loginTimeout = COUNT.milliseconds,
        socketTimeout = COUNT.milliseconds,
        cancelTimeout = COUNT.milliseconds,
        prepareThreshold = COUNT,
        statementCacheSize = COUNT,
        fetchSize = COUNT,
        isBatchRewritten = false,
    )

    val postgresCoordinationModel: PostgresCoordinationModel = PostgresCoordinationModel(
        isEnabled = true,
        schema = TEXT,
        isAsynchronousAllowed = true,
    )

    val postgresCredentialsModel: PostgresCredentialsModel = PostgresCredentialsModel(
        user = TEXT,
        password = Secret(REDACTED),
        passwordFile = TEXT,
    )

    val postgresEndpointModel: PostgresEndpointModel = PostgresEndpointModel(
        host = TEXT,
        port = COUNT,
        database = TEXT,
        schema = TEXT,
        failoverHosts = listOf(TEXT),
        hostRecheck = COUNT.milliseconds,
    )

    val postgresExposedModel: PostgresExposedModel = PostgresExposedModel(
        isEnabled = true,
        fetchSize = COUNT,
        streamBuffer = COUNT,
    )

    val postgresHandshakeModel: PostgresHandshakeModel = PostgresHandshakeModel(
        channelBinding = ChannelBinding.Require,
        negotiation = TlsNegotiation.Direct,
        isClassicAllowed = true,
    )

    val postgresMigrationModel: PostgresMigrationModel = PostgresMigrationModel(
        mode = MigrationMode.Validate,
        mount = TEXT,
        directory = TEXT,
        schema = TEXT,
        table = TEXT,
        isSchemaCreated = true,
        statementTimeout = COUNT.milliseconds,
        lockTimeout = COUNT.milliseconds,
    )

    val postgresPoolModel: PostgresPoolModel = PostgresPoolModel(
        maxSize = COUNT,
        minIdle = COUNT,
        borrowTimeout = COUNT.milliseconds,
        validationTimeout = COUNT.milliseconds,
        maxLifetime = COUNT.milliseconds,
        idleTimeout = COUNT.milliseconds,
        keepalive = COUNT.milliseconds,
        leakDetection = COUNT.milliseconds,
    )

    val postgresTransactionModel: PostgresTransactionModel = PostgresTransactionModel(
        isolation = Isolation.Serializable,
        lockTimeout = COUNT.milliseconds,
        statementTimeout = COUNT.milliseconds,
        idleTimeout = COUNT.milliseconds,
        timeout = COUNT.milliseconds,
        attempts = COUNT,
    )

    val postgresReplicaModel: PostgresReplicaModel = PostgresReplicaModel(
        hostNames = listOf(TEXT),
        preference = ReadPreference.ReplicaPreferred,
        maxLagBytes = COUNT.toLong(),
        maxDelay = COUNT.milliseconds,
        checkInterval = COUNT.milliseconds,
        catchUpTimeout = COUNT.milliseconds,
        isPositionTracked = true,
    )

    val postgresTenancyModel: PostgresTenancyModel = PostgresTenancyModel(
        mode = TenancyMode.Row,
        setting = TEXT,
        schemaPrefix = TEXT,
        sharedSchemaNames = listOf(TEXT),
    )

    val postgresTelemetryModel: PostgresTelemetryModel = PostgresTelemetryModel(
        isStatementTraced = true,
        isDiagnosed = true,
        slowTransaction = COUNT.milliseconds,
    )

    val postgresNotificationModel: PostgresNotificationModel = PostgresNotificationModel(
        isEnabled = true,
        bufferCapacity = COUNT,
        pollInterval = COUNT.milliseconds,
        retry = COUNT.milliseconds,
        maxRetry = COUNT.milliseconds,
    )

    val postgresOutboxModel: PostgresOutboxModel = PostgresOutboxModel(
        isEnabled = true,
        schema = TEXT,
        batchSize = COUNT,
        pollInterval = COUNT.milliseconds,
        lease = COUNT.milliseconds,
        publishTimeout = COUNT.milliseconds,
        maxAttempts = COUNT,
        retry = COUNT.milliseconds,
        maxRetry = COUNT.milliseconds,
    )

    val postgresModel: PostgresModel = PostgresModel(
        applicationName = TEXT,
        endpoint = postgresEndpointModel,
        credentials = postgresCredentialsModel,
        owner = postgresCredentialsModel,
        tls = TlsMaterial(anchorNames = listOf(TEXT)),
        handshake = postgresHandshakeModel,
        isPlaintext = true,
        profile = Profile.TransactionPooler,
        pool = postgresPoolModel,
        connection = postgresConnectionModel,
        transactions = postgresTransactionModel,
        replicas = postgresReplicaModel,
        tenancy = postgresTenancyModel,
        telemetry = postgresTelemetryModel,
        migrations = postgresMigrationModel,
        notifications = postgresNotificationModel,
        outbox = postgresOutboxModel,
        exposed = postgresExposedModel,
        coordination = postgresCoordinationModel,
        rotationInterval = COUNT.milliseconds,
        isConnectedOnStart = false,
        drainTimeout = COUNT.milliseconds,
    )
}
