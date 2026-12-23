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
import kotlinx.serialization.Serializable

private const val DEFAULT: String = "default"

private const val LIMIT_MESSAGE: String = "must be between 1 and ${AdmissionBuilder.MAX_LIMIT}"

/**
 * The admission of a listener in the section `server`, as an [AdmissionBuilder] reads it; a property that is absent
 * keeps the default of its kind of listener.
 *
 * ```yaml
 * server:
 *   mesh:
 *     admission:
 *       mode: observe
 *       maxLimit: 4096
 * ```
 *
 * The bounds are checked when the section is applied, against the defaults of the listener.
 *
 * @property mode what the listener does with a call it would refuse.
 * @property algorithm how the limit is found.
 * @property initialLimit the limit when the listener starts.
 * @property minLimit the smallest limit.
 * @property maxLimit the largest limit.
 * @property probes the calls of `critical-plus` routes served at once.
 * @property streams the streams served at once.
 * @since 1.0.0
 */
@Serializable
public class ServerAdmission(
    public val mode: AdmissionMode? = null,
    public val algorithm: AdmissionAlgorithm? = null,
    public val initialLimit: Int? = null,
    public val minLimit: Int? = null,
    public val maxLimit: Int? = null,
    public val probes: Int? = null,
    public val streams: Int? = null,
) : Validatable {
    private val facts: List<Any?> get() = listOf(mode, algorithm, initialLimit, minLimit, maxLimit, probes, streams)

    override fun ValidationScope.validate() {
        if (initialLimit != null && initialLimit !in 1..AdmissionBuilder.MAX_LIMIT) {
            fail(::initialLimit, LIMIT_MESSAGE, ViolationCodes.INVALID_ADMISSION)
        }
        if (minLimit != null && minLimit !in 1..AdmissionBuilder.MAX_LIMIT) {
            fail(::minLimit, LIMIT_MESSAGE, ViolationCodes.INVALID_ADMISSION)
        }
        if (maxLimit != null && maxLimit !in 1..AdmissionBuilder.MAX_LIMIT) {
            fail(::maxLimit, LIMIT_MESSAGE, ViolationCodes.INVALID_ADMISSION)
        }
        if (probes != null && probes !in 1..AdmissionBuilder.MAX_PROBES) {
            fail(::probes, "must be between 1 and ${AdmissionBuilder.MAX_PROBES}", ViolationCodes.INVALID_ADMISSION)
        }
        if (streams != null && streams !in 1..AdmissionBuilder.MAX_STREAMS) {
            fail(::streams, "must be between 1 and ${AdmissionBuilder.MAX_STREAMS}", ViolationCodes.INVALID_ADMISSION)
        }
    }

    internal fun applyTo(builder: AdmissionBuilder) {
        mode?.let { chosen -> builder.mode = chosen }
        algorithm?.let { chosen -> builder.algorithm = chosen }
        initialLimit?.let { limit -> builder.initialLimit = limit }
        minLimit?.let { limit -> builder.minLimit = limit }
        maxLimit?.let { limit -> builder.maxLimit = limit }
        probes?.let { count -> builder.probes = count }
        streams?.let { count -> builder.streams = count }
    }

    override fun equals(other: Any?): Boolean = other is ServerAdmission && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String {
        val named = listOf(
            "mode" to mode,
            "algorithm" to algorithm,
            "initialLimit" to initialLimit,
            "minLimit" to minLimit,
            "maxLimit" to maxLimit,
            "probes" to probes,
            "streams" to streams,
        )
        val shown = named.joinToString { (name, value) -> "$name=${value ?: DEFAULT}" }
        return "ServerAdmission($shown)"
    }
}
