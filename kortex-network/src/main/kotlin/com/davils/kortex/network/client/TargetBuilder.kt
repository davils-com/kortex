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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.tls.TlsContext

/**
 * Describes a service this service calls: its static endpoints and the TLS it is reached with on the mesh.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TargetBuilder internal constructor(private val service: String) : ValidatingBuilder<Target>() {
    private val endpoints: MutableList<Endpoint> = mutableListOf()
    private var resilience: Resilience? = null
    private var locality: Locality? = null

    override val subject: String get() = "target"

    /**
     * The TLS context of krypt the mesh endpoints of this service are reached with, such as one whose authorizer
     * accepts only the SPIFFE id of this service; the context of [ClientsBuilder.tls] when it is null.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tls: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name the endpoints of this service identify themselves with, the last segment of their SPIFFE id
     * `spiffe://<trust domain>/service/<name>`; the name of the service itself by default. A target that names a
     * service by another name, such as an authority that runs within the control plane, sets the name of that service.
     *
     * Whatever the TLS context accepts, a call on the mesh reaches only a server with this identity, and a call over
     * IPC only a listener of Kortex whose service has this name.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var identity: String = service
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds an endpoint of the service on the mesh.
     *
     * @param host the host name or IP address of the instance.
     * @param port the port of its mesh listener.
     * @throws IllegalArgumentException when [host] is no host name and no IP address or [port] is 0.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun mesh(host: String, port: Port) {
        checkOpen()
        endpoints += Endpoint.Mesh(host, port)
    }

    /**
     * Adds an endpoint of the service on the same host.
     *
     * @param address the address of its IPC listener.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun ipc(address: IpcAddress) {
        checkOpen()
        endpoints += Endpoint.Ipc(address)
    }

    /**
     * Configures how the calls to this service are retried and throttled, in place of the resilience of the clients.
     *
     * @param block the configuration, starting at the defaults.
     * @since 1.0.0
     */
    public fun resilience(block: ResilienceBuilder.() -> Unit) {
        resilience = nested(ResilienceBuilder(Resilience.DEFAULT), ::resilience, block)
    }

    /**
     * Configures how the calls to this service prefer endpoints near the caller, in place of the locality of the
     * clients, such as `locality { isCrossRegion = true }` for a service that may fail over to another region.
     *
     * @param block the configuration, starting at the defaults.
     * @since 1.0.0
     */
    public fun locality(block: LocalityBuilder.() -> Unit) {
        locality = nested(LocalityBuilder(), ::locality, block)
    }

    override fun assemble(): Target = Target(
        service = service,
        endpoints = endpoints.toList(),
        tls = tls,
        resilience = resilience,
        locality = locality,
        identity = identity,
    )
}
