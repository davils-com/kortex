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

package com.davils.kortex.network.server

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The admission of a listener: how many calls it serves at once before it refuses more, decided before the body of a
 * call is read.
 *
 * A call takes a permit of an adaptive limit whose size [algorithm] finds between [minLimit] and [maxLimit], starting
 * at [initialLimit], from the time its handler takes. Calls of lower criticality are refused first: a `sheddable` call
 * only while less than three quarters of the limit is in use, a `sheddable-plus` call below nine tenths, a `critical`
 * call below the limit and a `critical-plus` call, such as a health probe or a heartbeat, below a quarter above it;
 * when even that is refused, a `critical-plus` call takes one of [probes] permits held back for it. Streaming routes
 * take one of [streams] permits instead, so that a stream never holds a permit of the limit. A call whose
 * deadline is shorter than the time its operation usually takes is refused as well, once the operation has been
 * measured often enough.
 *
 * Immutable and thread-safe.
 *
 * @property mode what the listener does with a call it would refuse.
 * @property algorithm how the limit is found.
 * @property initialLimit the limit when the listener starts, and the limit of [AdmissionAlgorithm.Fixed].
 * @property minLimit the smallest limit.
 * @property maxLimit the largest limit, at most [AdmissionBuilder.MAX_LIMIT].
 * @property probes the calls of `critical-plus` routes served at once, at most [AdmissionBuilder.MAX_PROBES].
 * @property streams the streams served at once, at most [AdmissionBuilder.MAX_STREAMS].
 * @since 1.0.0
 */
public class Admission internal constructor(
    public val mode: AdmissionMode,
    public val algorithm: AdmissionAlgorithm,
    public val initialLimit: Int,
    public val minLimit: Int,
    public val maxLimit: Int,
    public val probes: Int,
    public val streams: Int,
) : Validatable {
    private val facts: List<Any> get() = listOf(mode, algorithm, initialLimit, minLimit, maxLimit, probes, streams)

    override fun ValidationScope.validate() {
        if (minLimit !in 1..AdmissionBuilder.MAX_LIMIT) {
            fail(
                ::minLimit,
                LIMIT_MESSAGE,
                ViolationCodes.INVALID_ADMISSION,
            )
        }
        if (maxLimit !in minLimit..AdmissionBuilder.MAX_LIMIT) {
            fail(
                ::maxLimit,
                "must be between the smallest limit and ${AdmissionBuilder.MAX_LIMIT}",
                ViolationCodes.INVALID_ADMISSION,
            )
        }
        if (initialLimit !in minLimit..maxLimit) {
            fail(::initialLimit, "must be between the smallest and the largest limit", ViolationCodes.INVALID_ADMISSION)
        }
        if (probes !in 1..AdmissionBuilder.MAX_PROBES) fail(::probes, PROBES_MESSAGE, ViolationCodes.INVALID_ADMISSION)
        if (streams !in 1..AdmissionBuilder.MAX_STREAMS) {
            fail(
                ::streams,
                STREAMS_MESSAGE,
                ViolationCodes.INVALID_ADMISSION,
            )
        }
    }

    override fun equals(other: Any?): Boolean = other is Admission && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "Admission($mode, $algorithm, limit=$initialLimit in $minLimit..$maxLimit, probes=$probes, streams=$streams)"

    internal companion object {
        private const val LIMIT_MESSAGE: String = "must be between 1 and ${AdmissionBuilder.MAX_LIMIT}"
        private const val PROBES_MESSAGE: String = "must be between 1 and ${AdmissionBuilder.MAX_PROBES}"
        private const val STREAMS_MESSAGE: String = "must be between 1 and ${AdmissionBuilder.MAX_STREAMS}"
        private const val PUBLIC_INITIAL: Int = 64
        private const val PUBLIC_MIN: Int = 16
        private const val PUBLIC_MAX: Int = 1_024
        private const val MESH_MAX: Int = 2_048
        private const val IPC_INITIAL: Int = 32
        private const val IPC_MIN: Int = 8
        private const val BOOTSTRAP_LIMIT: Int = 32

        val PUBLIC: Admission = defaults(initial = PUBLIC_INITIAL, min = PUBLIC_MIN, max = PUBLIC_MAX)

        val MESH: Admission = defaults(initial = PUBLIC_INITIAL, min = PUBLIC_MIN, max = MESH_MAX)

        val IPC: Admission = defaults(initial = IPC_INITIAL, min = IPC_MIN, max = PUBLIC_MAX)

        val BOOTSTRAP: Admission = Admission(
            mode = AdmissionMode.Enforce,
            algorithm = AdmissionAlgorithm.Fixed,
            initialLimit = BOOTSTRAP_LIMIT,
            minLimit = BOOTSTRAP_LIMIT,
            maxLimit = BOOTSTRAP_LIMIT,
            probes = AdmissionBuilder.DEFAULT_PROBES,
            streams = AdmissionBuilder.DEFAULT_PROBES,
        )

        private fun defaults(initial: Int, min: Int, max: Int): Admission = Admission(
            mode = AdmissionMode.Enforce,
            algorithm = AdmissionAlgorithm.Gradient2,
            initialLimit = initial,
            minLimit = min,
            maxLimit = max,
            probes = AdmissionBuilder.DEFAULT_PROBES,
            streams = AdmissionBuilder.DEFAULT_STREAMS,
        )
    }
}
