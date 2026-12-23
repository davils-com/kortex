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
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The timeouts of the clients in the section `clients`, as a [TimeoutsBuilder] reads them.
 *
 * ```yaml
 * clients:
 *   timeouts:
 *     connect: 500ms
 *     answer: 5s
 * ```
 *
 * @property connect how long an attempt may take to open a connection, the handshake of TLS included.
 * @property answer how long an endpoint may take until its answer begins.
 * @since 1.0.0
 */
@Serializable
public class ClientsTimeouts(
    @Serializable(with = DurationText::class)
    public val connect: Duration = TimeoutsBuilder.DEFAULT_CONNECT,
    @Serializable(with = DurationText::class)
    public val answer: Duration = TimeoutsBuilder.DEFAULT_ANSWER,
) : Validatable {
    private val timeouts: Timeouts get() = Timeouts(connect = connect, answer = answer)

    override fun ValidationScope.validate() {
        with(timeouts) { validate() }
    }

    internal fun applyTo(builder: TimeoutsBuilder) {
        builder.connect = connect
        builder.answer = answer
    }

    override fun equals(other: Any?): Boolean = other is ClientsTimeouts && timeouts == other.timeouts

    override fun hashCode(): Int = timeouts.hashCode()

    override fun toString(): String = "ClientsTimeouts(connect=$connect, answer=$answer)"
}
