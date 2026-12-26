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
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tls.ChannelBinding
import com.davils.kostgres.core.tls.TlsNegotiation
import com.davils.kostgres.core.transaction.Isolation
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal object FullModels {
    private const val ORDERS: String = "orders"
    private const val SALES: String = "sales"
    const val ANCHOR: String = "ca.crt"
    const val SERVICE: String = "service"
    const val PHRASE: String = "phrase-for-tests"

    val credentials: PostgresCredentialsModel = PostgresCredentialsModel(user = ORDERS, passwordFile = SERVICE)

    val secret: PostgresCredentialsModel = PostgresCredentialsModel(user = ORDERS, password = Secret(PHRASE))

    val endpoint: PostgresEndpointModel = PostgresEndpointModel(
        port = 1,
        database = ORDERS,
        schema = SALES,
        failoverHosts = listOf("second.internal"),
        hostRecheck = 5.seconds,
    )

    val model: PostgresModel = PostgresModel(
        applicationName = ORDERS,
        endpoint = endpoint,
        credentials = credentials,
        owner = PostgresCredentialsModel(user = "owner", passwordFile = SERVICE),
        tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
        handshake = PostgresHandshakeModel(
            channelBinding = ChannelBinding.Require,
            negotiation = TlsNegotiation.Direct,
            isClassicAllowed = true,
        ),
        pool = PostgresPoolModel(maxSize = 4, minIdle = 1, leakDetection = 10.seconds),
        connection = PostgresConnectionModel(prepareThreshold = 3, statementCacheSize = 8, isBatchRewritten = false),
        transactions = PostgresTransactionModel(isolation = Isolation.Serializable, attempts = 2),
        replicas = PostgresReplicaModel(
            hostNames = listOf("replica.internal"),
            preference = ReadPreference.ReplicaPreferred,
            isPositionTracked = true,
        ),
        tenancy = PostgresTenancyModel(mode = TenancyMode.Row, sharedSchemaNames = listOf("public", "shared")),
        telemetry = PostgresTelemetryModel(isStatementTraced = true, isDiagnosed = true, slowTransaction = 2.seconds),
        migrations = PostgresMigrationModel(directory = "db", schema = SALES, isSchemaCreated = true),
        notifications = PostgresNotificationModel(isEnabled = true, bufferCapacity = 8),
        outbox = PostgresOutboxModel(isEnabled = true, batchSize = 10, pollInterval = 100.milliseconds),
        exposed = PostgresExposedModel(isEnabled = true, fetchSize = 10, streamBuffer = 20),
        coordination = PostgresCoordinationModel(schema = "coordination", isAsynchronousAllowed = true),
        rotationInterval = 2.minutes,
        isConnectedOnStart = false,
        drainTimeout = 1.seconds,
    )

    val migrating: PostgresMigrationModel = PostgresMigrationModel(
        mode = MigrationMode.Validate,
        mount = "scripts",
        schema = "sales",
    )
}
