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
import kotlin.time.Duration

/**
 * How long a call waits for an endpoint before it counts the endpoint as failed and tries the next one.
 *
 * A host that is gone does not refuse a connection, it only never answers, and neither does one behind a network that
 * drops its packets. Without these limits a call would wait for it as long as the operating system does, which is
 * minutes.
 *
 * The body of a call counts as progress: the limit of the answer starts anew with every part of the body that is sent,
 * so that a steady upload may take longer. An endpoint that takes no more of the body counts as failed; a body whose
 * source stops ends the call without counting against the endpoint.
 *
 * Immutable and thread-safe.
 *
 * @property connect how long an attempt may take to open a connection, the handshake of TLS included.
 * @property answer how long an endpoint may take until its answer begins, that of a stream included,
 *   counted from the last part of the body it was sent.
 * @since 1.0.0
 */
public class Timeouts internal constructor(public val connect: Duration, public val answer: Duration) : Validatable {
    override fun ValidationScope.validate() {
        val limits = TimeoutsBuilder.MIN_TIMEOUT..TimeoutsBuilder.MAX_TIMEOUT
        if (connect !in limits) fail(::connect, RANGE_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        if (answer !in limits) fail(::answer, RANGE_MESSAGE, ViolationCodes.OUT_OF_RANGE)
    }

    override fun equals(other: Any?): Boolean = other is Timeouts && connect == other.connect && answer == other.answer

    override fun hashCode(): Int = listOf(connect, answer).hashCode()

    override fun toString(): String = "Timeouts(connect=$connect, answer=$answer)"

    internal companion object {
        private const val RANGE_MESSAGE: String = "must be between 10 milliseconds and ten minutes"

        val DEFAULT: Timeouts =
            Timeouts(connect = TimeoutsBuilder.DEFAULT_CONNECT, answer = TimeoutsBuilder.DEFAULT_ANSWER)
    }
}
