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

package com.davils.kortex.addon.authguard

import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val LONGEST_AUDIENCE: Int = 200
private val services: Regex = Regex("[a-z][a-z0-9-]{0,62}")
private val updates: ClosedRange<Duration> = 100.milliseconds..1.minutes
private val criticalOutages: ClosedRange<Duration> = 1.seconds..1.hours
private val outages: ClosedRange<Duration> = 10.seconds..1.hours

/**
 * How an agent checks the tokens of the calls it gets.
 *
 * Immutable and thread-safe.
 *
 * @property service the name of the service with the addon `Auth`, as the clients of the agent know it.
 * @property audience the name a token has to be meant for; the name of the agent by default.
 * @property updateTime how often the agent asks what ended or changed, which is how long a session that ended still
 * opens this agent.
 * @property outageTime how long the agent goes on with what it knows while the auth service does not answer. After
 * that it refuses every token.
 * @property criticalOutageTime how long the auth service may be away before critical permissions are refused;
 * never longer than [outageTime].
 * @param trustedProxies the networks of the load balancers in front of the agent.
 * @since 1.0.0
 */
@Serializable
public class AuthGuardModel(
    public val service: String = "auth",
    public val audience: String? = null,
    @Serializable(with = DurationText::class)
    public val updateTime: Duration = 2.seconds,
    @Serializable(with = DurationText::class)
    public val outageTime: Duration = 5.minutes,
    @Serializable(with = DurationText::class)
    public val criticalOutageTime: Duration = 30.seconds,
    @SerialName("proxies")
    private val trustedProxies: List<String> = emptyList(),
) : Validatable {
    /**
     * The networks of the load balancers in front of the agent, whose `X-Forwarded-For` counts.
     *
     * @since 1.0.0
     */
    @Transient
    public val proxies: List<String> = trustedProxies.immutableList()

    private val facts: List<Any?>
        get() = listOf(service, audience, updateTime, outageTime, criticalOutageTime, trustedProxies)

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val isNamed = services.matches(service)
        if (!isNamed) fail(::service, "must be the name of a service", ViolationCodes.INVALID_NAME)
        val isMeant = audience == null || isAudience(audience)
        if (!isMeant) fail(::audience, "must be a name without a blank", ViolationCodes.INVALID_NAME)
        between(property = ::updateTime, duration = updateTime, range = updates)
        between(property = ::outageTime, duration = outageTime, range = outages)
        between(property = ::criticalOutageTime, duration = criticalOutageTime, range = criticalOutages)
        val areNetworks = proxies.all { network -> IpNetwork.parseOrNull(network) != null }
        if (!areNetworks) fail(::proxies, "must be networks such as 10.0.0.0/8", ViolationCodes.INVALID_NETWORK)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthGuardModel && facts == other.facts

    /**
     * Hashes the values.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the values.
     *
     * @return the model as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val meant = audience?.let(SafeText::quoted) ?: "none"
        return "AuthGuardModel(service=${SafeText.quoted(service)}, audience=$meant, updateTime=$updateTime, " +
            "outageTime=$outageTime, criticalOutageTime=$criticalOutageTime, proxies=${proxies.map(SafeText::quoted)})"
    }

    private fun isAudience(name: String): Boolean =
        name.length in 1..LONGEST_AUDIENCE && name.none { found -> found.isWhitespace() || found.isISOControl() }

    private fun ValidationScope.between(property: KProperty<*>, duration: Duration, range: ClosedRange<Duration>) {
        if (duration in range) return
        fail(property, "must be from ${range.start} to ${range.endInclusive}", ViolationCodes.INVALID_DURATION)
    }
}
