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

package com.davils.kortex.addon.redis.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kortex.addon.redis.RedisClusterBuilder
import com.davils.kortex.addon.redis.RedisSentinelBuilder
import com.davils.kredis.cache.CacheBuilder
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.pubsub.PubSubBuilder

internal class RedisSteps(
    clients: List<ClientBuilder.() -> Unit>,
    clusters: List<RedisClusterBuilder.() -> Unit>,
    sentinels: List<RedisSentinelBuilder.() -> Unit>,
    subscriptions: List<PubSubBuilder.() -> Unit>,
    caches: Map<String, List<CacheBuilder.() -> Unit>>,
) {
    val clients: List<ClientBuilder.() -> Unit> = clients.immutableList()
    val clusters: List<RedisClusterBuilder.() -> Unit> = clusters.immutableList()
    val sentinels: List<RedisSentinelBuilder.() -> Unit> = sentinels.immutableList()
    val subscriptions: List<PubSubBuilder.() -> Unit> = subscriptions.immutableList()
    val caches: Map<String, List<CacheBuilder.() -> Unit>> = caches.immutableMap()
}
