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

import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kortex.addon.redis.ViolationCodes
import com.davils.kredis.cluster.ClusterBuilder
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.SentinelBuilder

internal fun ValidationScope.fitting(model: RedisModel) {
    located(model)
    val isUnverifiable = !model.isPlaintext && model.tls.anchors.isEmpty()
    if (isUnverifiable) fail(model::tls, "must name the anchors that vouch for the server", ViolationCodes.TLS_MISMATCH)
    if (model.caches.size > MAX_CACHES) {
        fail(model::caches, "must be at most $MAX_CACHES caches", ViolationCodes.INVALID_SIZE)
    }
    if (model.topology != RedisTopology.Single) spread(model)
    if (model.topology != RedisTopology.Sentinel && model.sentinelCredentials != null) {
        fail(model::sentinelCredentials, "needs the topology Sentinel", ViolationCodes.TOPOLOGY_MISMATCH)
    }
}

private fun ValidationScope.located(model: RedisModel) {
    val isSentinel = model.topology == RedisTopology.Sentinel
    val port = SentinelBuilder.DEFAULT_PORT.takeIf { isSentinel } ?: ServerAddress.DEFAULT_PORT
    val most = when (model.topology) {
        RedisTopology.Single -> 1
        RedisTopology.Cluster -> ClusterBuilder.MAX_SEEDS
        RedisTopology.Sentinel -> SentinelBuilder.MAX_SENTINELS
    }
    addresses(property = model::addresses, texts = model.addresses, range = 1..most, port = port)
    val isLacking = model.topology == RedisTopology.Single && model.readFrom == ReadFrom.Replica
    if (isLacking && model.replicas.isEmpty()) {
        fail(model::readFrom, "needs at least one replica", ViolationCodes.TOPOLOGY_MISMATCH)
    }
}

private fun ValidationScope.spread(model: RedisModel) {
    val isCluster = model.topology == RedisTopology.Cluster
    val conflicts = listOfNotNull(
        (model::pubSub to "needs a single server").takeIf { model.pubSub.isEnabled },
        (model::caches to "need a single server").takeIf { model.caches.isNotEmpty() },
        (model::replicas to "are found by the service itself").takeIf { model.replicas.isNotEmpty() },
        (model::database to "must be 0 in a cluster").takeIf { isCluster && model.database != 0 },
    )
    conflicts.forEach { (property, reason) -> fail(property, reason, ViolationCodes.TOPOLOGY_MISMATCH) }
}
