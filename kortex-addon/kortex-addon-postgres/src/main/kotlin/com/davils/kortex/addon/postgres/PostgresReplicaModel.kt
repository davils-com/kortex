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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.atLeast
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.addon.postgres.internal.servers
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kortex.core.configuration.DurationText
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.replica.ReplicaBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The replicas of a [PostgresModel] that serve reads.
 *
 * Immutable and thread-safe.
 *
 * @param hostNames the replicas, on the port of the endpoint.
 * @property preference where a read goes unless it says otherwise.
 * @property maxLagBytes how many bytes of the log a replica may be behind and still serve.
 * @property maxDelay how long a replica may be behind and still serve.
 * @property checkInterval how often the replicas are checked, at least 100 milliseconds.
 * @property catchUpTimeout how long a read waits for a replica to catch up with a position.
 * @property isPositionTracked whether every write reports the position a read may wait for.
 * @since 1.0.0
 */
@Serializable
public class PostgresReplicaModel(
    @SerialName("hosts")
    private val hostNames: List<String> = emptyList(),
    public val preference: ReadPreference = ReadPreference.Primary,
    public val maxLagBytes: Long = ReplicaBuilder.DEFAULT_MAX_LAG.bytes,
    @Serializable(with = DurationText::class)
    public val maxDelay: Duration = ReplicaBuilder.DEFAULT_MAX_DELAY,
    @Serializable(with = DurationText::class)
    public val checkInterval: Duration = ReplicaBuilder.DEFAULT_CHECK_INTERVAL,
    @Serializable(with = DurationText::class)
    public val catchUpTimeout: Duration = Duration.ZERO,
    @SerialName("trackPosition")
    public val isPositionTracked: Boolean = false,
) : Validatable {
    /**
     * The replicas, on the port of the endpoint.
     *
     * @since 1.0.0
     */
    @Transient
    public val hosts: List<String> = hostNames.immutableList()

    private val facts: List<Any?>
        get() = listOf(
            hostNames,
            preference,
            maxLagBytes,
            maxDelay,
            checkInterval,
            catchUpTimeout,
            isPositionTracked,
        )

    /**
     * Requires every value of the replicas to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        servers(property = ::hosts, hosts = hosts, most = Limits.MAX_REPLICAS)
        if (maxLagBytes < 1L) fail(::maxLagBytes, "must be positive", ViolationCodes.INVALID_SIZE)
        positive(::maxDelay, maxDelay)
        atLeast(property = ::checkInterval, duration = checkInterval, minimum = 100.milliseconds)
        atLeast(property = ::catchUpTimeout, duration = catchUpTimeout, minimum = Duration.ZERO)
    }

    /**
     * Compares the replicas.
     *
     * @param other the other object.
     * @return `true` if [other] is the same replicas.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresReplicaModel && facts == other.facts

    /**
     * Hashes the replicas.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the replicas, never a secret.
     *
     * @return the replicas as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresReplicaModel(hosts=${shown(hosts)}, preference=$preference, maxLagBytes=$maxLagBytes, " +
            "maxDelay=$maxDelay, checkInterval=$checkInterval, catchUpTimeout=$catchUpTimeout, " +
            "isPositionTracked=$isPositionTracked)"
}
