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

package com.davils.kortex.core.deadline

import com.davils.kore.core.budget.Deadline
import com.davils.kortex.core.Limits
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The time a call has left, carried from service to service in the header [HEADER] as the milliseconds that remain,
 * so that a callee never works on for a caller that already gave up. It is also the element of a coroutine context
 * that carries the deadline within a service; see [currentDeadline].
 *
 * Immutable and thread-safe; [remaining] shrinks as time passes.
 *
 * @property deadline the deadline of Kore behind it.
 * @since 1.0.0
 */
public class CallDeadline(public val deadline: Deadline) : AbstractCoroutineContextElement(Key) {
    /**
     * The time that remains, never negative.
     *
     * @since 1.0.0
     */
    public val remaining: Duration get() = deadline.remaining

    /**
     * Whether no time remains.
     *
     * @since 1.0.0
     */
    public val isExpired: Boolean get() = deadline.isExpired

    /**
     * The value of [HEADER] for a call that leaves now: the whole milliseconds that remain.
     *
     * @since 1.0.0
     */
    public val header: String get() = remaining.inWholeMilliseconds.toString()

    override fun toString(): String = "CallDeadline(remaining=$remaining)"

    /**
     * The key of the deadline in a coroutine context, and the factories of deadlines.
     *
     * @since 1.0.0
     */
    public companion object Key : CoroutineContext.Key<CallDeadline> {
        /**
         * The name of the header that carries the milliseconds that remain.
         *
         * @since 1.0.0
         */
        public const val HEADER: String = "kortex-deadline"

        private const val MAX_DIGITS: Int = 10

        /**
         * Starts a deadline that ends after [budget], cut to [Limits.MAX_DEADLINE].
         *
         * @param budget the time the call has; a negative budget has already expired.
         * @param timeSource the time source of the service.
         * @return the deadline.
         * @since 1.0.0
         */
        public fun after(budget: Duration, timeSource: TimeSource = TimeSource.Monotonic): CallDeadline {
            val bounded = budget.coerceIn(minimumValue = Duration.ZERO, maximumValue = Limits.MAX_DEADLINE)
            return CallDeadline(Deadline.after(bounded, timeSource))
        }

        /**
         * Reads the header [HEADER] a caller sent: at most ten decimal digits of milliseconds, cut to
         * [Limits.MAX_DEADLINE].
         *
         * @param header the value of the header, which may come from an attacker.
         * @param timeSource the time source of the service.
         * @return the deadline, or null when [header] is not such a number.
         * @since 1.0.0
         */
        public fun parse(header: String, timeSource: TimeSource = TimeSource.Monotonic): CallDeadline? {
            val isNumber = header.length in 1..MAX_DIGITS && header.all { char -> char in '0'..'9' }
            val milliseconds = header.takeIf { isNumber }?.toLong() ?: return null
            return after(milliseconds.milliseconds, timeSource)
        }
    }
}
