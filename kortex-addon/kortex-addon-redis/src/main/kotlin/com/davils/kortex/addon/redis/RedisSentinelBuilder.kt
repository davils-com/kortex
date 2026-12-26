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
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.endpoint.AddressMapBuilder
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.SentinelBuilder
import kotlin.time.Duration

/**
 * Describes the sentinels of [RedisBuilder]; [RedisBuilder.client] describes the connections to the primary and its
 * replicas, [watch] those to the sentinels.
 *
 * @param target what kredis builds the client of Sentinel from.
 * @param watches what describes the connections to the sentinels.
 * @since 1.0.0
 */
@DavilsDsl
public class RedisSentinelBuilder internal constructor(
    private val target: SentinelBuilder,
    private val watches: MutableList<ClientBuilder.() -> Unit>,
) {
    /**
     * The name the sentinels give the primary; `mymaster` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var master: String by target::master

    /**
     * How often the primary is looked up; 30 seconds by default. A failover is noticed at once.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var refreshInterval: Duration by target::refreshInterval

    /**
     * Whether replicas serve reads, which can be behind the primary; [ReadFrom.Primary] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var readFrom: ReadFrom by target::readFrom

    /**
     * Names a sentinel; from 1 to 16 of them.
     *
     * @param host the host name or address of the sentinel.
     * @param port the port of the sentinel.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun sentinel(host: String, port: Port = SentinelBuilder.DEFAULT_PORT) {
        target.sentinel(host, port)
    }

    /**
     * Describes the connections to the sentinels, with TLS and credentials of their own. The addon itself declares the
     * endpoint, the name and the telemetry.
     *
     * @param block the description, as kredis takes it.
     * @since 1.0.0
     */
    public fun watch(block: ClientBuilder.() -> Unit) {
        watches += block
    }

    /**
     * Decides which of the addresses the sentinels announce the service uses; every one by default. Pin the network
     * of the servers with it.
     *
     * @param predicate whether an announced address is used; it must be fast and safe from many threads.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun acceptAddress(predicate: (ServerAddress) -> Boolean) {
        target.acceptAddress(predicate)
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
