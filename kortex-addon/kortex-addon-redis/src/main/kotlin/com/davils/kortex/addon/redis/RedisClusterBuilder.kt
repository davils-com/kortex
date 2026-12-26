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

package com.davils.kortex.addon.redis

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kredis.cluster.ClusterBuilder
import com.davils.kredis.core.endpoint.AddressMapBuilder
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.replica.ReadFrom
import kotlin.time.Duration

/**
 * Describes the cluster of [RedisBuilder]; [RedisBuilder.client] describes the connections to its nodes.
 *
 * @param target what kredis builds the cluster from.
 * @since 1.0.0
 */
@DavilsDsl
public class RedisClusterBuilder internal constructor(private val target: ClusterBuilder) {
    /**
     * How often the nodes and their slots are looked up; 30 seconds by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var refreshInterval: Duration by target::refreshInterval

    /**
     * The least time between two lookups that a redirect asks for, up to [refreshInterval]; 1 second by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var minRefreshInterval: Duration by target::minRefreshInterval

    /**
     * How long a lookup takes at most; 10 seconds by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var refreshTimeout: Duration by target::refreshTimeout

    /**
     * How many redirects a command follows, from 1 to 16; 5 by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxRedirects: Int by target::maxRedirects

    /**
     * Whether replicas serve reads, which can be behind their primary; [ReadFrom.Primary] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var readFrom: ReadFrom by target::readFrom

    /**
     * Names a node the service asks for the others; from 1 to 64 of them.
     *
     * @param host the host name or address of the node.
     * @param port the port of the node.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun seed(host: String, port: Port = ServerAddress.DEFAULT_PORT) {
        target.seed(host, port)
    }

    /**
     * Describes how the addresses the servers announce become the ones the service reaches, such as behind a proxy.
     *
     * @param block the description, as kredis takes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun addressMap(block: AddressMapBuilder.() -> Unit) {
        target.addressMap(block)
    }
}
