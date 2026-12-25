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

package com.davils.kortex.controlplane.etcd

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.kvant.core.config.TimeoutsBuilder
import kotlinx.serialization.Serializable
import kotlin.reflect.KProperty0
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val defaultCall: Duration = 5.seconds
private val defaultAttempt: Duration = 2.seconds

/**
 * The timeouts of the client of etcd in the section `etcd`, written as `5s` or `1m 30s`. A call takes at most 5 seconds
 * and an attempt 2 seconds by default, less than a caller on the mesh waits for its answer; the others default to the
 * defaults of kvant.
 *
 * ```yaml
 * timeouts:
 *   call: 5s
 *   attempt: 1s
 * ```
 *
 * Every timeout must be positive and finite, which `--check` refuses already.
 *
 * Immutable and thread-safe.
 *
 * @property connect how long a connection to a member may take.
 * @property call how long a call may take with all its attempts.
 * @property attempt how long one attempt of a read may take before it is tried on another member.
 * @property streamProbe how long a watch may be silent before its member is asked whether it is alive.
 * @since 1.0.0
 */
@Serializable
public class EtcdTimeouts(
    @Serializable(with = DurationText::class)
    public val connect: Duration = TimeoutsBuilder.DEFAULT_CONNECT,
    @Serializable(with = DurationText::class)
    public val call: Duration = defaultCall,
    @Serializable(with = DurationText::class)
    public val attempt: Duration = defaultAttempt,
    @Serializable(with = DurationText::class)
    public val streamProbe: Duration = TimeoutsBuilder.DEFAULT_STREAM_PROBE,
) : Validatable {
    private val facts: List<Duration> get() = listOf(connect, call, attempt, streamProbe)

    /**
     * Requires every duration to be positive and finite, as the client of etcd does.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val timeouts = listOf(::connect, ::call, ::attempt, ::streamProbe)
        timeouts.filterNot(::isFitting).forEach { property ->
            fail(property, "must be positive and finite", ViolationCodes.INVALID_TIMEOUT)
        }
    }

    /**
     * Compares the timeouts.
     *
     * @param other the other object.
     * @return `true` if [other] has the same timeouts.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is EtcdTimeouts && facts == other.facts

    /**
     * Hashes the timeouts.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the timeouts.
     *
     * @return the timeouts as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "EtcdTimeouts(connect=$connect, call=$call, attempt=$attempt, streamProbe=$streamProbe)"
}

private fun isFitting(timeout: KProperty0<Duration>): Boolean = timeout.get().isPositive() && timeout.get().isFinite()
