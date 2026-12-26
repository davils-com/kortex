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

package com.davils.kortex.addon.postgres.internal

import com.davils.konnect.core.port.Port
import com.davils.kore.core.size.DataSize
import com.davils.kortex.addon.postgres.PostgresBuilder
import com.davils.kortex.addon.postgres.PostgresConnectionModel
import com.davils.kortex.addon.postgres.PostgresEndpointModel
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.addon.postgres.PostgresPoolModel
import com.davils.kortex.addon.postgres.PostgresReplicaModel
import com.davils.kortex.addon.postgres.PostgresTelemetryModel
import com.davils.kortex.addon.postgres.PostgresTenancyModel
import com.davils.kortex.addon.postgres.PostgresTransactionModel
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.connection.ConnectionBuilder
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.name.Identifier
import com.davils.krypt.tls.TlsContext

internal fun PostgresBuilder.connected(model: PostgresModel, credentials: CredentialsProvider, tls: TlsContext?) {
    val port = Port(model.endpoint.port)
    val attempts = model.transactions.attempts
    database {
        applicationName = model.applicationName
        profile = model.profile
        this.credentials = credentials
        credentialsRefresh = model.rotationInterval
        isPlaintextPasswordAllowed = model.isPlaintext
        located(model.endpoint, port)
        connected(model.connection, model.profile)
        transacted(model.transactions)
        replicated(model.replicas, port)
        resilience { this.attempts = attempts }
        tls {
            context = tls
            isDisabled = model.isPlaintext
            channelBinding = model.handshake.channelBinding
            negotiation = model.handshake.negotiation
        }
    }
}

internal fun PostgresBuilder.pooled(model: PostgresPoolModel) {
    pool {
        maxSize = model.maxSize
        minIdle = model.minIdle ?: model.maxSize
        borrowTimeout = model.borrowTimeout
        validationTimeout = model.validationTimeout
        maxLifetime = model.maxLifetime
        idleTimeout = model.idleTimeout
        keepalive = model.keepalive
        leakDetection = model.leakDetection
    }
}

internal fun PostgresBuilder.separated(model: PostgresTenancyModel) {
    tenancy {
        mode = model.mode
        setting = model.setting
        schemaPrefix = model.schemaPrefix
        sharedSchemas = model.sharedSchemas.map(::Identifier)
    }
}

internal fun PostgresBuilder.observed(model: PostgresTelemetryModel) {
    isStatementTraced = model.isStatementTraced
    isDiagnosed = model.isDiagnosed
    slowTransaction = model.slowTransaction
}

private fun DatabaseBuilder.located(model: PostgresEndpointModel, port: Port) {
    endpoint {
        host = model.host
        this.port = port
        database = model.database
        schema = model.schema?.let(::Identifier)
        hostRecheck = model.hostRecheck
        model.failover.forEach { host -> failover(host, port) }
    }
}

private fun DatabaseBuilder.connected(model: PostgresConnectionModel, profile: Profile) {
    val preparing = ConnectionBuilder.DEFAULT_PREPARE_THRESHOLD.takeIf { profile == Profile.Direct } ?: 0
    connection {
        connectTimeout = model.connectTimeout
        loginTimeout = model.loginTimeout
        socketTimeout = model.socketTimeout
        cancelTimeout = model.cancelTimeout
        prepareThreshold = model.prepareThreshold ?: preparing
        statementCacheSize = model.statementCacheSize
        fetchSize = model.fetchSize
        isBatchRewritten = model.isBatchRewritten
    }
}

private fun DatabaseBuilder.transacted(model: PostgresTransactionModel) {
    transactions {
        isolation = model.isolation
        lockTimeout = model.lockTimeout
        statementTimeout = model.statementTimeout
        idleTimeout = model.idleTimeout
        timeout = model.timeout
    }
}

private fun DatabaseBuilder.replicated(model: PostgresReplicaModel, port: Port) {
    replicas {
        preference = model.preference
        maxLag = DataSize(model.maxLagBytes)
        maxDelay = model.maxDelay
        checkInterval = model.checkInterval
        catchUpTimeout = model.catchUpTimeout
        isPositionTracked = model.isPositionTracked
        model.hosts.forEach { host -> replica(host, port) }
    }
}
