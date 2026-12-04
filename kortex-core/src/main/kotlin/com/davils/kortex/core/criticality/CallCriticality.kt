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

package com.davils.kortex.core.criticality

import com.davils.kore.core.concurrency.Criticality
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * The [Criticality] of a call, carried from service to service in the header [HEADER] and within a service as the
 * element of a coroutine context; see [currentCriticality].
 *
 * A caller sends it in [HEADER]; a listener lets a caller lower it, raises it at most to the ceiling of the listener
 * and grants [Criticality.CriticalPlus] only through the declaration of a route.
 *
 * Immutable and thread-safe.
 *
 * @property level the level of the call.
 * @since 1.0.0
 */
public class CallCriticality(public val level: Criticality) : AbstractCoroutineContextElement(Key) {
    /**
     * The value of [HEADER] for a call that leaves with this level.
     *
     * @since 1.0.0
     */
    public val header: String get() = level.token

    override fun toString(): String = "CallCriticality(${level.token})"

    /**
     * The key of the criticality in a coroutine context, and the reading of the header.
     *
     * @since 1.0.0
     */
    public companion object Key : CoroutineContext.Key<CallCriticality> {
        /**
         * The name of the header that carries the level of a call.
         *
         * @since 1.0.0
         */
        public const val HEADER: String = "kortex-criticality"

        /**
         * Reads the header [HEADER] a caller sent.
         *
         * @param header the value of the header, which may come from an attacker; only the exact token of a level
         *   within the bound of [Criticality.parseOrNull] is read.
         * @return the criticality, or null when [header] names no level.
         * @since 1.0.0
         */
        public fun parse(header: String): CallCriticality? = Criticality.parseOrNull(header)?.let(::CallCriticality)
    }
}
