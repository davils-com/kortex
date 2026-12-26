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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.network.client

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kapi.runtime.client.ApiClient
import com.davils.kapi.runtime.client.ClientSettingsBuilder
import com.davils.kapi.runtime.client.apiClient
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kapi.runtime.client.pipeline.CallPhase
import com.davils.kapi.runtime.core.destination.destinationPolicy
import com.davils.kollect.core.Family
import com.davils.kollect.core.meter.Counter
import com.davils.kontinuity.policy.Policy
import com.davils.kortex.core.tuning.Tunable
import com.davils.kortex.network.client.internal.Balancer
import com.davils.kortex.network.client.internal.Ejection
import com.davils.kortex.network.client.internal.Picks
import com.davils.kortex.network.client.internal.Propagation
import com.davils.kortex.network.client.internal.Resolution
import com.davils.kortex.network.client.internal.ServiceEngine
import com.davils.kortex.network.client.internal.ServiceResilience
import com.davils.kortex.network.client.internal.isServiceName
import com.davils.kortex.network.client.internal.isUnserved
import com.davils.kortex.network.client.internal.meshOnlyPlugin
import com.davils.kortex.network.client.internal.triedPlugin
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The clients of the services a service calls, the instance of the addon [Clients].
 *
 * A client is created on its first use and kept until the service stops. Every call of a client is sent to one
 * instance of its service: on the same host over IPC when [ClientsConfiguration.isIpcPreferred] and there is one,
 * otherwise on the mesh with mutual TLS. Streams of server-sent events and upgrades go over the mesh only. An
 * instance whose calls failed [ClientsConfiguration.ejectionFailures] times in a row is left out for
 * [ClientsConfiguration.ejection], unless it is the last one.
 *
 * An instance is reached only when it proves that it belongs to the service: on the mesh its certificate must name
 * the service in its SPIFFE id `spiffe://<trust domain>/service/<service>`, besides everything the TLS context asks
 * for, and over IPC a listener of Kortex refuses a call that was meant for another service with 421. So an instance
 * that registers the address of another service gets no call of that service there. A target whose instances carry
 * another name sets [TargetBuilder.identity].
 *
 * The API clients of one service share one retry budget and one adaptive throttle, set as the resilience and the
 * protection of every [api] client before its own configuration runs; see [Resilience]. A retry goes to an instance
 * the call did not try yet, as long as there is one that may take it. A call refused with
 * `kortex-rejection: overload` or `drain` reached no handler and is retried on another instance even when it is not
 * idempotent, as long as its body can be sent again; a call refused for its deadline is never retried. Only the
 * listeners of Kortex write `kortex-rejection`; a route must never set it itself.
 *
 * Thread-safe.
 *
 * @property configuration how the clients reach the services.
 * @since 1.0.0
 */
public class ServiceClients internal constructor(
    public val configuration: ClientsConfiguration,
    private val context: AddonContext,
    private val tuned: Tunable<ClientsModel>,
) {
    private val resolution: Resolution = Resolution(configuration.targets, configuration.discovery)
    private val picked: Family<Counter> = Picks.family(context.meters)
    private val clients: ConcurrentHashMap<String, HttpClient> = ConcurrentHashMap()
    private val meshClients: ConcurrentHashMap<String, HttpClient> = ConcurrentHashMap()
    private val engines: ConcurrentHashMap<String, ServiceEngine> = ConcurrentHashMap()
    private val resiliences: ConcurrentHashMap<String, ServiceResilience> = ConcurrentHashMap()
    private val closed: AtomicBoolean = AtomicBoolean(false)

    /**
     * Returns the HTTP client of [service], whose requests name the service as their host, such as
     * `https://payments/orders`; the scheme, the host and the port are replaced by those of the chosen instance.
     *
     * A request that finds no instance fails with [UnreachableServiceException]. Prefer [api], whose generated
     * operations return their failures as values.
     *
     * @param service the name of the service.
     * @return the client, the same one for every call with the same name.
     * @throws IllegalArgumentException when [service] is not the name of a service.
     * @throws IllegalStateException when the clients were closed by the shutdown of the service.
     * @since 1.0.0
     */
    public fun http(service: String): HttpClient {
        require(isServiceName(service)) { "Not the name of a service: $service" }
        check(!closed.load()) { "The clients of the service were closed" }
        return clients.computeIfAbsent(service, ::clientOf)
    }

    /**
     * Returns a client of kapi for the generated operations of [service], with the meters, the tracer, the events
     * and the time source of the service, the default retries and circuit breaker of kapi, and the trace and the
     * deadline of the calling coroutine sent along as `traceparent`, `tracestate` and `kortex-deadline`. A request ends
     * at the deadline or after its timeout, whichever comes first.
     *
     * Its base URL is `https://<service>`; its destinations allow only that host.
     *
     * @param service the name of the service.
     * @param configure changes the settings, such as the resilience of the client.
     * @return a new client on the HTTP client of [service].
     * @throws IllegalArgumentException when [service] is not the name of a service.
     * @throws IllegalStateException when the clients were closed by the shutdown of the service.
     * @throws com.davils.kore.core.validation.ValidationException when the settings are invalid.
     * @since 1.0.0
     */
    public fun api(service: String, configure: ClientSettingsBuilder.() -> Unit = {}): ApiClient =
        clientOf(http = http(service), service = service, policy = ServiceResilience::resilience, configure = configure)

    /**
     * Returns a client like [api] whose calls go over the mesh only, even when an instance is on the same host, so that
     * the certificates of both sides prove who calls whom.
     *
     * Take it for a service that decides by the SPIFFE id of its caller, or whose answers have to be genuine, such as
     * the keys that verify tokens. A service without an endpoint on the mesh cannot be reached this way.
     *
     * @param service the name of the service.
     * @param configure changes the settings, such as the resilience of the client.
     * @return a new client on the mesh endpoints of [service].
     * @throws IllegalArgumentException when [service] is not the name of a service.
     * @throws IllegalStateException when the clients were closed by the shutdown of the service.
     * @throws com.davils.kore.core.validation.ValidationException when the settings are invalid.
     * @since 1.0.0
     */
    public fun overMesh(service: String, configure: ClientSettingsBuilder.() -> Unit = {}): ApiClient {
        val _ = http(service)
        val http = meshClients.computeIfAbsent(service) { name ->
            httpOn(checkNotNull(engines[name])) { install(meshOnlyPlugin) }
        }
        return clientOf(
            http = http,
            service = service,
            policy = ServiceResilience::resilience,
            configure = configure,
        )
    }

    /**
     * Returns a client like [api] for writes that must not be handled twice, even when their method is idempotent,
     * such as a `PUT` that takes a claim and refuses the second one.
     *
     * A call is sent again only when it provably reached no handler: no connection came about, or it was refused with
     * `kortex-rejection: overload` or `drain`. When a connection breaks before the answer, the call fails and its
     * outcome is unknown.
     *
     * @param service the name of the service.
     * @param configure changes the settings, such as the timeout of the client.
     * @return a new client on the HTTP client of [service].
     * @throws IllegalArgumentException when [service] is not the name of a service.
     * @throws IllegalStateException when the clients were closed by the shutdown of the service.
     * @throws com.davils.kore.core.validation.ValidationException when the settings are invalid.
     * @since 1.0.0
     */
    public fun apiOnce(service: String, configure: ClientSettingsBuilder.() -> Unit = {}): ApiClient = clientOf(
        http = http(service),
        service = service,
        policy = ServiceResilience::handledOnce,
        configure = configure,
    )

    private fun clientOf(
        http: HttpClient,
        service: String,
        policy: (ServiceResilience) -> Policy,
        configure: ClientSettingsBuilder.() -> Unit,
    ): ApiClient {
        val shared = resiliences.computeIfAbsent(service) { name ->
            ServiceResilience(service = name, settings = configuration.resilienceOf(name), context = context)
        }
        return apiClient(http) {
            name = service
            baseUrl = SCHEME + service
            destinations = destinationPolicy { hosts = setOf(service) }
            meters = context.meters
            tracer = context.tracer
            events = context.events
            timeSource = context.timeSource
            resilience = policy(shared)
            protection = shared.protection
            unserved = ::isUnserved
            timeout = Timeout(request = CALL_TIMEOUT)
            intercept(CallPhase.Prepare, Propagation.NAME, Propagation { timeout })
            configure()
        }
    }

    override fun toString(): String = "ServiceClients(${clients.keys})"

    internal fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        clients.values.forEach(HttpClient::close)
        meshClients.values.forEach(HttpClient::close)
        engines.values.forEach(ServiceEngine::close)
    }

    private fun clientOf(service: String): HttpClient {
        val balancer = Balancer(
            balancing = configuration.balancing,
            isIpcPreferred = configuration.isIpcPreferred,
            entropy = context.entropy,
            timeSource = context.timeSource,
            locality = configuration.localityOf(service),
            picks = Picks.of(family = picked, service = service),
        )
        val engine = ServiceEngine(
            service = service,
            identity = configuration.identityOf(service),
            discovery = resolution,
            balancer = balancer,
            ejection = ::ejectionNow,
            tls = configuration.tlsOf(service),
            timeouts = configuration.timeouts,
            ipcDispatcher = context.dispatcher,
        )
        engines[service] = engine
        return httpOn(engine) { }
    }

    private fun httpOn(engine: ServiceEngine, extra: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(engine) {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout)
        install(triedPlugin)
        extra()
    }

    private fun ejectionNow(): Ejection {
        val model = tuned.value.value
        return Ejection(failures = model.ejectionFailures, duration = model.ejection)
    }

    private companion object {
        private const val SCHEME: String = "https://"
        private val CALL_TIMEOUT: Duration = 1.minutes
    }
}
