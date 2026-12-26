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

import com.davils.kollect.core.health.HealthIndicator
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.Cluster
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.sentinel.Sentinel
import kotlin.time.Duration

internal class Connection(
    val commands: BlockingCommands,
    val indicator: HealthIndicator,
    val client: Client? = null,
    val cluster: Cluster? = null,
    val sentinel: Sentinel? = null,
    private val reach: suspend () -> Outcome<*, ClientFailure>,
    private val drain: suspend (Duration) -> Boolean,
    private val close: AutoCloseable,
) : AutoCloseable {
    suspend fun reached(): Outcome<*, ClientFailure> = reach()

    suspend fun drained(timeout: Duration): Boolean = drain(timeout)

    override fun close() {
        close.close()
    }

    companion object {
        fun of(client: Client): Connection = Connection(
            commands = client,
            indicator = client,
            client = client,
            reach = client::connect,
            drain = client::drain,
            close = client,
        )

        fun of(cluster: Cluster): Connection = Connection(
            commands = cluster,
            indicator = cluster,
            cluster = cluster,
            reach = cluster::refresh,
            drain = cluster::drain,
            close = cluster,
        )

        fun of(sentinel: Sentinel): Connection = Connection(
            commands = sentinel,
            indicator = sentinel,
            sentinel = sentinel,
            reach = sentinel::client,
            drain = sentinel::drain,
            close = sentinel,
        )
    }
}
