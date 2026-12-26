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

package com.davils.kortex.addon.redis.fixture

import com.davils.konfig.core.secret.Secret
import com.davils.kortex.addon.redis.RedisCacheModel
import com.davils.kortex.addon.redis.RedisConnectionModel
import com.davils.kortex.addon.redis.RedisCredentialsModel
import com.davils.kortex.addon.redis.RedisDiscoveryModel
import com.davils.kortex.addon.redis.RedisLimitModel
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.addon.redis.RedisPoolModel
import com.davils.kortex.addon.redis.RedisPubSubModel
import com.davils.kortex.addon.redis.RedisResilienceModel
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.pubsub.Overflow
import kotlin.time.Duration.Companion.milliseconds

internal object DistinctModels {
    private const val TEXT: String = "distinct"
    private const val REDACTED: String = "****"
    private const val COUNT: Int = 77

    val redisCacheModel: RedisCacheModel = RedisCacheModel(
        isNear = true,
        nearEntries = COUNT,
        nearLifetime = COUNT.milliseconds,
    )

    val redisConnectionModel: RedisConnectionModel = RedisConnectionModel(
        connectTimeout = COUNT.milliseconds,
        commandTimeout = COUNT.milliseconds,
        multiplexing = COUNT,
        heartbeatInterval = COUNT.milliseconds,
        heartbeatTimeout = COUNT.milliseconds,
    )

    val redisCredentialsModel: RedisCredentialsModel = RedisCredentialsModel(
        user = TEXT,
        password = Secret(REDACTED),
        passwordFile = TEXT,
    )

    val redisDiscoveryModel: RedisDiscoveryModel = RedisDiscoveryModel(
        refreshInterval = COUNT.milliseconds,
        minRefreshInterval = COUNT.milliseconds,
        refreshTimeout = COUNT.milliseconds,
        maxRedirects = COUNT,
    )

    val redisLimitModel: RedisLimitModel = RedisLimitModel(
        maxBulkLength = COUNT,
        maxElements = COUNT.toLong(),
        maxReplyBytes = COUNT.toLong(),
    )

    val redisPoolModel: RedisPoolModel = RedisPoolModel(
        maxSize = COUNT,
        minIdle = COUNT,
        borrowTimeout = COUNT.milliseconds,
        maxAge = COUNT.milliseconds,
        maxIdle = COUNT.milliseconds,
    )

    val redisResilienceModel: RedisResilienceModel = RedisResilienceModel(
        attempts = COUNT,
        isUncertainRetried = true,
    )

    val redisPubSubModel: RedisPubSubModel = RedisPubSubModel(
        isEnabled = true,
        bufferCapacity = COUNT,
        overflow = Overflow.DropLatest,
    )

    val redisModel: RedisModel = RedisModel(
        topology = RedisTopology.Cluster,
        addressNames = listOf(TEXT),
        replicaNames = listOf(TEXT),
        master = TEXT,
        database = COUNT,
        readFrom = ReadFrom.PreferReplica,
        clientName = TEXT,
        credentials = redisCredentialsModel,
        sentinelCredentials = redisCredentialsModel,
        tls = TlsMaterial(anchorNames = listOf(TEXT)),
        isClassicAllowed = true,
        isPlaintext = true,
        pool = redisPoolModel,
        connection = redisConnectionModel,
        resilience = redisResilienceModel,
        limits = redisLimitModel,
        discovery = redisDiscoveryModel,
        pubSub = redisPubSubModel,
        describedCaches = mapOf(TEXT to redisCacheModel),
        isDiagnosed = true,
        rotationInterval = COUNT.milliseconds,
        isConnectedOnStart = false,
        drainTimeout = COUNT.milliseconds,
    )
}
