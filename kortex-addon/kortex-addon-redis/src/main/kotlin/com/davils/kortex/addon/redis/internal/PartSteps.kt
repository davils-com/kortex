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
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.sentinel.SentinelBuilder
import com.davils.krypt.tls.TlsContext

internal fun RedisBuilder.spread(model: RedisModel, credentials: CredentialsProvider?, tls: TlsContext?) {
    when (model.topology) {
        RedisTopology.Single -> Unit
        RedisTopology.Cluster -> clustered(model)
        RedisTopology.Sentinel -> watched(model = model, credentials = credentials, tls = tls)
    }
}

internal fun RedisBuilder.parts(model: RedisModel) {
    if (model.pubSub.isEnabled) {
        pubSub {
            bufferCapacity = model.pubSub.bufferCapacity
            overflow = model.pubSub.overflow
        }
    }
    model.caches.forEach { (name, described) ->
        cache(name) {
            nearCache {
                isEnabled = described.isNear
                maxEntries = described.nearEntries
                lifetime = described.nearLifetime
            }
        }
    }
}

private fun RedisBuilder.clustered(model: RedisModel) {
    val seeds = model.addresses.mapNotNull { text -> addressOf(text) }
    cluster {
        refreshInterval = model.discovery.refreshInterval
        minRefreshInterval = model.discovery.minRefreshInterval
        refreshTimeout = model.discovery.refreshTimeout
        maxRedirects = model.discovery.maxRedirects
        readFrom = model.readFrom
        seeds.forEach { seed -> seed(seed.host.toString(), seed.port) }
    }
}

private fun RedisBuilder.watched(model: RedisModel, credentials: CredentialsProvider?, tls: TlsContext?) {
    val sentinels = model.addresses.mapNotNull { text -> addressOf(text, SentinelBuilder.DEFAULT_PORT) }
    sentinel {
        master = model.master
        refreshInterval = model.discovery.refreshInterval
        readFrom = model.readFrom
        sentinels.forEach { found -> sentinel(found.host.toString(), found.port) }
        watch {
            secured(model = model, credentials = credentials, tls = tls)
            tuned(model)
        }
    }
}
