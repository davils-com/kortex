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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import kotlin.time.Duration

/**
 * How a service calls the other services, as [ClientsBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property targets the services with static endpoints, by name.
 * @property tls the TLS context of the mesh unless a target names its own.
 * @property discovery where endpoints come from besides the targets, or null.
 * @property balancing how a call chooses among the endpoints.
 * @property isIpcPreferred whether a call takes an endpoint over IPC when there is one.
 * @property ejectionFailures the failures in a row before an endpoint is left out.
 * @property ejection how long a failed endpoint is left out.
 * @property timeouts how long a call waits for an endpoint before it counts it as failed.
 * @property resilience how the calls to every service without a resilience of its own are retried and throttled.
 * @property locality how the calls prefer the endpoints of their own zone, cell and region.
 * @since 1.0.0
 */
public class ClientsConfiguration internal constructor(
    public val targets: Map<String, Target>,
    public val tls: TlsContext?,
    public val discovery: Discovery?,
    public val balancing: Balancing,
    public val isIpcPreferred: Boolean,
    public val ejectionFailures: Int,
    public val ejection: Duration,
    public val timeouts: Timeouts,
    public val resilience: Resilience,
    public val locality: Locality = Locality.DEFAULT,
) : Validatable {
    override fun ValidationScope.validate() {
        each(::targets, targets) { target -> checkTarget(target) }
        tls?.let { context -> within(::tls) { checkContext(context) } }
        if (ejectionFailures !in 1..ClientsBuilder.MAX_FAILURES) {
            fail(::ejectionFailures, FAILURES_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
        if (ejection.isPositive() && ejection <= ClientsBuilder.MAX_EJECTION) return
        fail(::ejection, "must be positive and at most ten minutes", ViolationCodes.OUT_OF_RANGE)
    }

    internal fun tlsOf(service: String): TlsContext? = targets[service]?.tls ?: tls

    internal fun identityOf(service: String): String = targets[service]?.identity ?: service

    internal fun resilienceOf(service: String): Resilience = targets[service]?.resilience ?: resilience

    internal fun localityOf(service: String): Locality = targets[service]?.locality ?: locality

    override fun toString(): String = "ClientsConfiguration(targets=${targets.keys}, balancing=$balancing)"

    private fun ValidationScope.checkTarget(target: Target) {
        val hasMesh = target.endpoints.any { endpoint -> endpoint is Endpoint.Mesh }
        if (target.endpoints.isEmpty() && discovery == null) fail(NO_ENDPOINT_MESSAGE, ViolationCodes.NO_ENDPOINT)
        val context = target.tls ?: tls
        if (hasMesh && context == null) fail(TLS_MESSAGE, ViolationCodes.TLS_REQUIRED)
        target.tls?.let { own -> checkContext(own) }
    }

    private fun ValidationScope.checkContext(context: TlsContext) {
        val configuration = context.configuration
        if (configuration.role != TlsRole.Client) fail(ROLE_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (configuration.trust.isSystemIncluded) fail(SYSTEM_TRUST_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (configuration.authorizer == null) fail(AUTHORIZER_MESSAGE, ViolationCodes.TLS_MISMATCH)
    }

    private companion object {
        private const val FAILURES_MESSAGE: String = "must be between 1 and ${ClientsBuilder.MAX_FAILURES}"
        private const val ROLE_MESSAGE: String = "must be a context of the client role"
        private const val NO_ENDPOINT_MESSAGE: String = "names no endpoint, and the clients have no discovery"
        private const val TLS_MESSAGE: String = "has endpoints on the mesh, but no TLS context reaches them"
        private const val SYSTEM_TRUST_MESSAGE: String =
            "must not trust the trust store of the JDK, which is read from the file system"
        private const val AUTHORIZER_MESSAGE: String = "must authorize the servers, such as by their SPIFFE ids"
    }
}
