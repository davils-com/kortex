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

package com.davils.kortex.core.trace

import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.core.Limits
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * The trace a call belongs to, as the Trace Context of the W3C carries it from service to service in the headers
 * `traceparent` and `tracestate`. It is also the element of a coroutine context that carries the trace within a
 * service; see [currentTrace].
 *
 * Immutable and thread-safe. A trace context never comes from text that breaks the format: [parse] refuses it.
 *
 * @property traceId the id of the trace: 32 lower-case hexadecimal digits, not all zero.
 * @property spanId the id of the span of the caller: 16 lower-case hexadecimal digits, not all zero.
 * @property isSampled whether the caller records the trace.
 * @property state the vendor state of `tracestate`, empty when there is none or it broke its format or limits.
 * @since 1.0.0
 */
public class TraceContext private constructor(
    public val traceId: String,
    public val spanId: String,
    public val isSampled: Boolean,
    public val state: String,
) : AbstractCoroutineContextElement(Key) {
    private val flags: String get() = SAMPLED.takeIf { isSampled } ?: UNSAMPLED

    /**
     * The value of the header `traceparent` of this context, in version `00`.
     *
     * @since 1.0.0
     */
    public val traceparent: String
        get() = VERSION + SEPARATOR + traceId + SEPARATOR + spanId + SEPARATOR + flags

    /**
     * Returns the context of a new span of the same trace, with the same sampling and state.
     *
     * @param entropy the source of the new span id; secure randomness by default.
     * @return the context of the new span.
     * @since 1.0.0
     */
    public fun child(entropy: Entropy = SecureEntropy): TraceContext = TraceContext(
        traceId = traceId,
        spanId = idOf(entropy, SPAN_BYTES),
        isSampled = isSampled,
        state = state,
    )

    override fun equals(other: Any?): Boolean = other is TraceContext &&
        other.traceId == traceId &&
        other.spanId == spanId &&
        other.isSampled == isSampled &&
        other.state == state

    override fun hashCode(): Int = listOf(traceId, spanId, isSampled, state).hashCode()

    override fun toString(): String = "TraceContext($traceparent)"

    /**
     * The key of the trace context in a coroutine context, and the factories of trace contexts.
     *
     * @since 1.0.0
     */
    public companion object Key : CoroutineContext.Key<TraceContext> {
        /**
         * The name of the header that carries the trace and the span.
         *
         * @since 1.0.0
         */
        public const val TRACEPARENT: String = "traceparent"

        /**
         * The name of the header that carries the vendor state.
         *
         * @since 1.0.0
         */
        public const val TRACESTATE: String = "tracestate"

        private const val VERSION: String = "00"
        private const val FUTURE_VERSION_INVALID: String = "ff"
        private const val SAMPLED: String = "01"
        private const val UNSAMPLED: String = "00"
        private const val SEPARATOR: Char = '-'
        private const val TRACE_BYTES: Int = 16
        private const val SPAN_BYTES: Int = 8
        private const val VERSION_LENGTH: Int = 2
        private const val FLAGS_LENGTH: Int = 2
        private const val SAMPLED_BIT: Int = 1
        private const val HEX_RADIX: Int = 16
        private const val TRACEPARENT_LENGTH: Int = 55
        private const val FLAGS_FIELD: Int = 3
        private const val FIELDS: Int = 4

        private val hex: Regex = Regex("[0-9a-f]+")
        private val member: Regex = Regex("""[a-z0-9][_0-9a-z*/@-]{0,255}=[\x20-\x2b\x2d-\x3c\x3e-\x7e]{0,255}""")

        /**
         * Starts a new trace.
         *
         * @param entropy the source of the ids; secure randomness by default.
         * @param isSampled whether the trace is recorded.
         * @return the context of the first span of the trace.
         * @since 1.0.0
         */
        public fun root(entropy: Entropy = SecureEntropy, isSampled: Boolean = true): TraceContext = TraceContext(
            traceId = idOf(entropy, TRACE_BYTES),
            spanId = idOf(entropy, SPAN_BYTES),
            isSampled = isSampled,
            state = "",
        )

        /**
         * Reads the headers `traceparent` and `tracestate` a caller sent.
         *
         * A `traceparent` of version `00` must be exactly 55 characters; one of a later version may carry more fields,
         * which are ignored. Upper-case digits, an id of zeros and the version `ff` are refused. A `tracestate` of more
         * than [Limits.MAX_TRACESTATE_LENGTH] characters or [Limits.MAX_TRACESTATE_MEMBERS] members, or with a broken
         * member, is dropped, as the Trace Context allows, while the trace itself is kept.
         *
         * @param traceparent the value of `traceparent`, which may come from an attacker.
         * @param tracestate the value of `tracestate`, or null when there is none.
         * @return the trace context, or null when [traceparent] breaks the format.
         * @since 1.0.0
         */
        public fun parse(traceparent: String, tracestate: String? = null): TraceContext? {
            val fields = fieldsOf(traceparent) ?: return null
            return TraceContext(
                traceId = fields[1],
                spanId = fields[2],
                isSampled = fields[FLAGS_FIELD].toInt(HEX_RADIX) and SAMPLED_BIT == SAMPLED_BIT,
                state = stateOf(tracestate.orEmpty()),
            )
        }

        private fun fieldsOf(text: String): List<String>? {
            val isExtended = text.length > TRACEPARENT_LENGTH && text[TRACEPARENT_LENGTH] == SEPARATOR
            val isFitting = text.length == TRACEPARENT_LENGTH || isExtended
            val fields = text.take(TRACEPARENT_LENGTH).split(SEPARATOR)
            val isValid = isFitting && fields.size == FIELDS && areValid(fields, text.length)
            return fields.takeIf { isValid }
        }

        private fun areValid(fields: List<String>, length: Int): Boolean {
            val version = fields[0]
            val isVersionValid = isHex(version, VERSION_LENGTH) && version != FUTURE_VERSION_INVALID
            val isLengthValid = version != VERSION || length == TRACEPARENT_LENGTH
            val areIdsValid = isId(fields[1], TRACE_BYTES) && isId(fields[2], SPAN_BYTES)
            return isVersionValid && isLengthValid && areIdsValid && isHex(fields[FLAGS_FIELD], FLAGS_LENGTH)
        }

        private fun isHex(text: String, length: Int): Boolean = text.length == length && hex.matches(text)

        private fun isId(text: String, bytes: Int): Boolean = isHex(text, bytes * 2) && text.any { char -> char != '0' }

        private fun stateOf(text: String): String {
            val trimmed = text.split(',').map { found -> found.trim(' ', '\t') }
            val members = trimmed.filter { found -> found.isNotEmpty() }
            val isFitting = text.length <= Limits.MAX_TRACESTATE_LENGTH &&
                members.size <= Limits.MAX_TRACESTATE_MEMBERS
            val isValid = isFitting && members.all { found -> member.matches(found) }
            val kept = members.takeIf { isValid }.orEmpty()
            return kept.joinToString(",")
        }

        private fun idOf(entropy: Entropy, bytes: Int): String {
            val drawn = generateSequence { entropy.nextBytes(bytes).toHexString() }
            return drawn.first { candidate -> candidate.any { char -> char != '0' } }
        }
    }
}
