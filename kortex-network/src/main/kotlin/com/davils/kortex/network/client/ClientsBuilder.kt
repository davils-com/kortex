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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.tls.TlsContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Describes how a service calls the other services: where they are, how calls are spread across their instances and
 * the TLS of the mesh.
 *
 * ```
 * install(Clients) {
 *     tls = meshClientContext
 *     target("payments") {
 *         mesh(host = "10.0.0.7", port = Port(9443))
 *         ipc(IpcAddress.Named(IpcName("payments")))
 *     }
 * }
 * ```
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ClientsBuilder internal constructor() : ValidatingBuilder<ClientsConfiguration>() {
    private val targets: MutableMap<String, Target> = linkedMapOf()
    private var timeouts: Timeouts? = null
    private var resilience: Resilience? = null
    private var locality: Locality? = null

    override val subject: String get() = "clients"

    /**
     * The TLS context of krypt the mesh endpoints are reached with unless a target names its own; of the client
     * role, without the trust store of the JDK, and with an authorizer of the servers, such as one that accepts the
     * SPIFFE ids of the trust domain.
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
     * Where the endpoints of services come from besides the static ones of the targets, such as the control plane;
     * null for the static endpoints only. When both name endpoints of a service, those of the discovery count.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var discovery: Discovery? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How a call chooses among the endpoints; [Balancing.PowerOfTwo] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var balancing: Balancing = Balancing.PowerOfTwo
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a call takes an endpoint on the same host over IPC when there is one; true by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isIpcPreferred: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many calls in a row may fail on an endpoint before it is left out; between 1 and [MAX_FAILURES].
     *
     * A call whose deadline or timeout passed counts as failed when the endpoint had at least 250 ms to begin its
     * answer. A call the caller cancelled for another reason does not count.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var ejectionFailures: Int = DEFAULT_FAILURES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long an endpoint that failed is left out before it is tried again; positive and at most [MAX_EJECTION].
     * An endpoint is never left out while it is the last one of its service.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var ejection: Duration = DEFAULT_EJECTION
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Configures how long a call waits for an endpoint before it counts it as failed; see [Timeouts].
     *
     * @param block the configuration, starting at the defaults.
     * @since 1.0.0
     */
    public fun timeouts(block: TimeoutsBuilder.() -> Unit) {
        timeouts = nested(TimeoutsBuilder(), ::timeouts, block)
    }

    /**
     * Configures how the calls to every service are retried and throttled; a target may declare its own.
     *
     * @param block the configuration, starting at the defaults.
     * @since 1.0.0
     */
    public fun resilience(block: ResilienceBuilder.() -> Unit) {
        resilience = nested(ResilienceBuilder(Resilience.DEFAULT), ::resilience, block)
    }

    /**
     * Configures how the calls prefer the endpoints of their own zone, cell and region; see [Locality].
     *
     * @param block the configuration, starting at the defaults.
     * @since 1.0.0
     */
    public fun locality(block: LocalityBuilder.() -> Unit) {
        locality = nested(LocalityBuilder(), ::locality, block)
    }

    /**
     * Describes a service this service calls; once per service.
     *
     * @param service the name of the service.
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun target(service: String, block: TargetBuilder.() -> Unit) {
        collect(target = targets, key = service, builder = TargetBuilder(service), property = ::targets, block = block)
    }

    override fun assemble(): ClientsConfiguration = ClientsConfiguration(
        targets = targets.toMap(),
        tls = tls,
        discovery = discovery,
        balancing = balancing,
        isIpcPreferred = isIpcPreferred,
        ejectionFailures = ejectionFailures,
        ejection = ejection,
        timeouts = timeouts ?: Timeouts.DEFAULT,
        resilience = resilience ?: Resilience.DEFAULT,
        locality = locality ?: Locality.DEFAULT,
    )

    /**
     * The defaults and limits of the clients.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The failures in a row before an endpoint is left out, unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_FAILURES: Int = 3

        /**
         * The most failures in a row that may be set.
         *
         * @since 1.0.0
         */
        public const val MAX_FAILURES: Int = 100

        /**
         * How long a failed endpoint is left out, unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_EJECTION: Duration = 10.seconds

        /**
         * The longest an endpoint may be left out.
         *
         * @since 1.0.0
         */
        public val MAX_EJECTION: Duration = 600.seconds
    }
}
