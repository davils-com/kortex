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

package com.davils.kortex.addon.redis.internal

import com.davils.kortex.addon.redis.RedisBuilder
import com.davils.kortex.addon.redis.RedisConnectionModel
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.addon.redis.RedisPoolModel
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.krypt.tls.TlsContext

internal fun RedisBuilder.connected(model: RedisModel, credentials: CredentialsProvider?, tls: TlsContext?) {
    val isSingle = model.topology == RedisTopology.Single
    val isTracked = model.caches.values.any { cache -> cache.isNear }
    client {
        secured(model = model, credentials = credentials, tls = tls)
        tuned(model)
        if (isSingle) located(model)
        if (isTracked) tracking { isEnabled = true }
    }
}

internal fun ClientBuilder.secured(model: RedisModel, credentials: CredentialsProvider?, tls: TlsContext?) {
    this.credentials = credentials
    isPlaintextCredentialsAllowed = model.isPlaintext
    reauthentication = model.rotationInterval.takeIf { credentials is FileCredentials }
    tls {
        context = tls
        isDisabled = model.isPlaintext
    }
}

internal fun ClientBuilder.tuned(model: RedisModel) {
    connected(model.connection, model.clientName)
    pooled(model.pool)
    resilience {
        attempts = model.resilience.attempts
        isUncertainRetried = model.resilience.isUncertainRetried
    }
    limits {
        maxBulkLength = model.limits.maxBulkLength
        maxElements = model.limits.maxElements
        maxReplyBytes = model.limits.maxReplyBytes
    }
}

private fun ClientBuilder.located(model: RedisModel) {
    val address = model.addresses.firstNotNullOf { text -> addressOf(text) }
    val copies = model.replicas.mapNotNull { text -> addressOf(text) }
    endpoint {
        host = address.host.toString()
        port = address.port
        database = model.database
    }
    replicas {
        readFrom = model.readFrom
        copies.forEach { copy -> replica(copy.host.toString(), copy.port) }
    }
}

private fun ClientBuilder.connected(model: RedisConnectionModel, name: String?) {
    connection {
        connectTimeout = model.connectTimeout
        commandTimeout = model.commandTimeout
        multiplexing = model.multiplexing
        clientName = name
        heartbeat {
            interval = model.heartbeatInterval
            timeout = model.heartbeatTimeout
        }
    }
}

private fun ClientBuilder.pooled(model: RedisPoolModel) {
    pool {
        maxSize = model.maxSize
        minIdle = model.minIdle
        borrowTimeout = model.borrowTimeout
        maxAge = model.maxAge
        maxIdle = model.maxIdle
    }
}
