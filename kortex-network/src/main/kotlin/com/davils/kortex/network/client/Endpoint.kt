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

package com.davils.kortex.network.client

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.kortex.network.internal.HostAddress

/**
 * Where an instance of a service is reached: on the mesh with mutual TLS, or on the same host over IPC.
 *
 * @since 1.0.0
 */
public sealed interface Endpoint {
    /**
     * Whether the instance stopped reporting to its control plane, so that it is only called when no other instance
     * the caller may reach is left.
     *
     * @since 1.0.0
     */
    public val isStale: Boolean

    /**
     * An instance on the mesh.
     *
     * Two endpoints are the same instance when their host and port are; the zone, cell, region, weight and staleness
     * only steer which one a call prefers, see [Locality].
     *
     * The host may come from the instance itself, so it is checked: a text with a port, a path, a query, a fragment,
     * a user or a space could send a call elsewhere and is refused.
     *
     * @property host the host name or IP address of the instance, without a port; an IPv6 address with or without
     *   brackets.
     * @property port the port of its mesh listener.
     * @property zone the zone the instance runs in, or `null` when unknown.
     * @property cell the cell the instance runs in, or `null` for the cell of the caller.
     * @property region the region the instance runs in, or `null` for the region of the caller.
     * @property weight the share of the calls the instance takes against the others of its tier, from 1 to
     *   [MAX_WEIGHT].
     * @property isStale whether the instance stopped reporting to its control plane.
     * @throws IllegalArgumentException when [host] is no host name and no IP address, [port] is 0 or [weight] is out
     *   of its range.
     * @since 1.0.0
     */
    public class Mesh(
        public val host: String,
        public val port: Port,
        public val zone: String? = null,
        public val cell: String? = null,
        public val region: String? = null,
        public val weight: Int = 1,
        override val isStale: Boolean = false,
    ) : Endpoint {
        internal val authority: String = HostAddress.parseOrNull(host)?.authority ?: host

        init {
            require(HostAddress.isHost(host)) { "An endpoint on the mesh names its host by a name or an IP address" }
            require(port != Port.MIN) { "An endpoint on the mesh names its port" }
            require(weight in 1..MAX_WEIGHT) { "The weight of an endpoint lies between 1 and $MAX_WEIGHT" }
        }

        override fun equals(other: Any?): Boolean = other is Mesh && other.host == host && other.port == port

        override fun hashCode(): Int = listOf(host, port).hashCode()

        override fun toString(): String = "Mesh($host:${port.value})"

        /**
         * The limits of an endpoint on the mesh.
         *
         * @since 1.0.0
         */
        public companion object {
            /**
             * The highest weight of an endpoint.
             *
             * @since 1.0.0
             */
            public const val MAX_WEIGHT: Int = 128
        }
    }

    /**
     * An instance on the same host.
     *
     * @property address the address of its IPC listener.
     * @property isStale whether the instance stopped reporting to its control plane.
     * @since 1.0.0
     */
    public class Ipc(public val address: IpcAddress, override val isStale: Boolean = false) : Endpoint {
        override fun equals(other: Any?): Boolean = other is Ipc && other.address.toString() == address.toString()

        override fun hashCode(): Int = address.toString().hashCode()

        override fun toString(): String = "Ipc($address)"
    }
}
