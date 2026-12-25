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
import com.davils.kortex.network.client.internal.isServiceName
import com.davils.krypt.tls.TlsContext

/**
 * A service this service calls, as [TargetBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property service the name of the service.
 * @property endpoints its static endpoints, in the order they were added.
 * @property tls the TLS context of its mesh endpoints, or null for the one of the clients.
 * @property resilience how the calls to the service are retried and throttled, or `null` for that of the clients.
 * @property locality how the calls to the service prefer endpoints near the caller, or `null` for that of the clients.
 * @property identity the name the endpoints of the service identify themselves with, usually [service].
 * @since 1.0.0
 */
public class Target internal constructor(
    public val service: String,
    public val endpoints: List<Endpoint>,
    public val tls: TlsContext?,
    public val resilience: Resilience? = null,
    public val locality: Locality? = null,
    public val identity: String = service,
) : Validatable {
    override fun ValidationScope.validate() {
        if (!isServiceName(service)) fail(::service, NAME_MESSAGE, ViolationCodes.INVALID_SERVICE)
        val isIdentified = identity == service || isServiceName(identity)
        if (!isIdentified) fail(::identity, NAME_MESSAGE, ViolationCodes.INVALID_SERVICE)
    }

    override fun toString(): String = "Target($service, $endpoints)"

    private companion object {
        private const val NAME_MESSAGE: String = "must be the name of a service, such as payments"
    }
}
