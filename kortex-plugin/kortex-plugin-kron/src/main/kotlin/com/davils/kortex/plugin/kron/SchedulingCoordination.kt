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

package com.davils.kortex.plugin.kron

import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * How the jobs of the section `scheduling` are coordinated across the instances of the service.
 *
 * ```yaml
 * coordination:
 *   mode: REQUIRED
 *   leadership: 15s
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property mode whether coordinated jobs need the coordination of the service.
 * @property leadership the term of the lead of the scheduler.
 * @property claimRetention how long the claim of a fire is kept.
 * @since 1.0.0
 */
@Serializable
public class SchedulingCoordination(
    public val mode: CoordinationMode = CoordinationMode.AUTOMATIC,
    @Serializable(with = DurationText::class)
    public val leadership: Duration = SchedulingBuilder.DEFAULT_LEADERSHIP,
    @Serializable(with = DurationText::class)
    public val claimRetention: Duration = SchedulingBuilder.DEFAULT_RETENTION,
) {
    private val facts: List<Any?> get() = listOf(mode, leadership, claimRetention)

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is SchedulingCoordination && facts == other.facts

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
        "SchedulingCoordination(mode=$mode, leadership=$leadership, claimRetention=$claimRetention)"
}
