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

package com.davils.kortex.network.client

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.core.configuration.isTrustDomain
import com.davils.kortex.network.client.internal.checkEjection
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

private const val UNUSED_MESSAGE: String = "apply only to the key material of the section, which names none"

/**
 * The section `clients` of the configuration of a service: how it calls the other services of the mesh, turned into
 * the configuration of [Clients] by [ClientsSection].
 *
 * ```yaml
 * clients:
 *   tls:
 *     identity:
 *       certificates: mesh/svid.pem
 *       key: mesh/svid.key
 *     anchors: [mesh/bundle.pem]
 *   trustDomains: [prod.example]
 *   targets:
 *     payments:
 *       hosts: [payments.prod.example]
 * ```
 *
 * Every service called on the mesh must present a certificate whose SPIFFE id lies in one of [trustDomains], anchored
 * in the anchors [tls] names for that trust domain; several trust domains with several authorities need
 * `domainAnchors`. Without
 * [tls] the context comes from the code, such as the credentials of the agent, which sets `tls` after the section;
 * the discovery of the mesh is set by the code as well. That context decides whom it trusts, so [trustDomains] are
 * refused then.
 *
 * Immutable and thread-safe.
 *
 * @property tls the key material of the calls on the mesh, or `null` for the context of the code.
 * @param trustDomainNames the trust domains whose services may be called, written as `trustDomains`.
 * @property balancing how a call picks an instance.
 * @property isIpcPreferred whether an instance on the same host is called over IPC first, written as `preferIpc`.
 * @property ejectionFailures how many failures in a row eject an instance.
 * @property ejection how long an ejected instance is left out.
 * @property timeouts how long a call waits for an instance before it counts it as failed.
 * @param targetsByService the services the service calls, written as `targets`.
 * @property resilience how the calls to every service are retried and throttled, or `null` for the defaults.
 * @property locality how the calls prefer the endpoints of their own zone, cell and region, or `null` for the
 *   defaults.
 * @since 1.0.0
 */
@Serializable
public class ClientsModel(
    public val tls: TlsMaterial? = null,
    @SerialName("trustDomains")
    private val trustDomainNames: List<String> = emptyList(),
    public val balancing: Balancing = Balancing.PowerOfTwo,
    @SerialName("preferIpc")
    public val isIpcPreferred: Boolean = true,
    public val ejectionFailures: Int = ClientsBuilder.DEFAULT_FAILURES,
    @Serializable(with = DurationText::class)
    public val ejection: Duration = ClientsBuilder.DEFAULT_EJECTION,
    public val timeouts: ClientsTimeouts = ClientsTimeouts(),
    @SerialName("targets")
    private val targetsByService: Map<String, ClientsTarget> = emptyMap(),
    public val resilience: ClientsResilience? = null,
    public val locality: ClientsLocality? = null,
) : Validatable {
    /**
     * The trust domains whose services may be called, such as `prod.example`.
     *
     * @since 1.0.0
     */
    @Transient
    public val trustDomains: List<String> = trustDomainNames.immutableList()

    /**
     * The services the service calls, by their names.
     *
     * @since 1.0.0
     */
    @Transient
    public val targets: Map<String, ClientsTarget> = targetsByService.immutableMap()

    private val facts: List<Any?>
        get() = listOf(
            tls,
            trustDomainNames,
            balancing,
            isIpcPreferred,
            ejectionFailures,
            ejection,
            timeouts,
            targetsByService,
            resilience,
            locality,
        )

    /**
     * Requires trust domains with key material and only with it, an ejection within the ranges of [ClientsBuilder] and
     * valid targets.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val isTrusting = tls == null || trustDomains.isNotEmpty()
        if (!isTrusting) fail(::trustDomains, "must name a trust domain", ViolationCodes.MISSING_TRUST_DOMAIN)
        val isEffective = tls != null || trustDomains.isEmpty()
        if (!isEffective) fail(::trustDomains, UNUSED_MESSAGE, ViolationCodes.WITHOUT_EFFECT)
        val isNamed = trustDomains.all(::isTrustDomain)
        if (!isNamed) fail(::trustDomains, "must name trust domains", ViolationCodes.INVALID_TRUST_DOMAIN)
        checkEjection(failures = ::ejectionFailures, ejection = ::ejection)
        each(::targets, targets) { target -> with(target) { validate() } }
        within(::timeouts) { with(timeouts) { validate() } }
        val retrying = resilience
        if (retrying != null) within(::resilience) { with(retrying) { validate() } }
        val placing = locality
        if (placing != null) within(::locality) { with(placing) { validate() } }
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ClientsModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ClientsModel(tls=${tls ?: "none"}, trustDomainNames=$trustDomainNames, balancing=$balancing, " +
            "isIpcPreferred=$isIpcPreferred, ejectionFailures=$ejectionFailures, ejection=$ejection, " +
            "timeouts=$timeouts, " +
            "targetsByService=$targetsByService, resilience=${resilience ?: "default"}, " +
            "locality=${locality ?: "default"})"
}
