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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kortex.addon.redis.RedisClusterBuilder
import com.davils.kortex.addon.redis.RedisConfiguration
import com.davils.kortex.addon.redis.RedisSentinelBuilder
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kredis.cluster.Cluster
import com.davils.kredis.cluster.cluster
import com.davils.kredis.core.Client
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.redis
import com.davils.kredis.sentinel.Sentinel
import com.davils.kredis.sentinel.sentinel
import com.davils.krypt.tls.TlsContext

internal class Connector(
    private val settings: RedisConfiguration,
    private val label: String,
    private val context: AddonContext,
) {
    val contexts: MutableSet<TlsContext> = mutableSetOf()

    fun open(): Connection = when (settings.topology) {
        RedisTopology.Single -> Connection.of(client())
        RedisTopology.Cluster -> Connection.of(clustered())
        RedisTopology.Sentinel -> Connection.of(watched())
    }

    private fun client(): Client {
        val opened = redis(context.scope, context.dispatcher) {
            name = label
            described(settings.steps.clients)
        }
        remember(opened)
        return opened
    }

    private fun clustered(): Cluster {
        probe(settings.steps.clients)
        return cluster(context.scope, context.dispatcher) {
            name = label
            meters = context.meters
            events = context.events
            logger = context.logger
            failures = context.failures
            val described = RedisClusterBuilder(this)
            settings.steps.clusters.forEach { step -> described.step() }
            node { described(settings.steps.clients) }
        }
    }

    private fun watched(): Sentinel {
        val watches = mutableListOf<ClientBuilder.() -> Unit>()
        probe(settings.steps.clients)
        val opened = sentinel(context.scope, context.dispatcher) {
            name = label
            meters = context.meters
            events = context.events
            logger = context.logger
            failures = context.failures
            val described = RedisSentinelBuilder(target = this, watches = watches)
            settings.steps.sentinels.forEach { step -> described.step() }
            node { described(settings.steps.clients) }
            sentinelNode { described(watches) }
        }
        var isValid = false
        try {
            probe(watches)
            isValid = true
        } finally {
            if (!isValid) opened.close()
        }
        return opened
    }

    private fun probe(steps: List<ClientBuilder.() -> Unit>) {
        val probed = redis(context.scope, context.dispatcher) {
            name = "$label.probe"
            steps.forEach { step -> step() }
            endpoint { host = "localhost" }
        }
        probed.use(::remember)
    }

    private fun remember(client: Client) {
        contexts += listOfNotNull(client.configuration.tls.context)
    }

    private fun ClientBuilder.described(steps: List<ClientBuilder.() -> Unit>) {
        logger = context.logger
        failures = context.failures
        telemetry {
            meters = context.meters
            tracer = context.tracer
            events = context.events
            clock = context.clock
            timeSource = context.timeSource
            isDiagnosticsEnabled = settings.isDiagnosed
        }
        steps.forEach { step -> step() }
    }
}
