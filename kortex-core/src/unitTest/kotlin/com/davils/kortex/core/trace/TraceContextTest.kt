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
import com.davils.kortex.core.Limits
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.withContext

private const val TRACE: String = "4bf92f3577b34da6a3ce929d0e0e4736"
private const val SPAN: String = "00f067aa0ba902b7"
private const val SAMPLED: String = "00-$TRACE-$SPAN-01"
private const val STATE: String = "congo=t61rcWkgMzE,rojo=00f067aa0ba902b7"
private const val ZERO_TRACE: String = "00000000000000000000000000000000"

private fun counting(): Entropy {
    var calls = 0
    return Entropy {
        calls += 1
        calls.toLong().takeIf { calls > ZEROED_DRAWS } ?: 0L
    }
}

private const val TRACEPARENT_LENGTH: Int = 55
private const val MEMBER_VALUE: Int = 256
private const val SECOND_KEY: String = ",c="
private const val ZEROED_DRAWS: Int = 2

private fun stateOfLength(length: Int): String {
    val first = "a=" + "b".repeat(MEMBER_VALUE)
    return first + SECOND_KEY + "d".repeat(length - first.length - SECOND_KEY.length)
}

private fun stateOf(members: Int): String = (1..members).joinToString(",") { index -> "k$index=v" }

class TraceContextTest : FunSpec({
    context("reading a traceparent") {
        test("keeps the trace, the span, the sampling and the state") {
            val context = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = STATE))
            context.traceId shouldBe TRACE
            context.spanId shouldBe SPAN
            context.isSampled shouldBe true
            context.state shouldBe STATE
            context.traceparent shouldBe SAMPLED
        }

        test("reads the sampling from the lowest bit of the flags") {
            checkNotNull(TraceContext.parse("00-$TRACE-$SPAN-00")).isSampled shouldBe false
            checkNotNull(TraceContext.parse("00-$TRACE-$SPAN-03")).isSampled shouldBe true
        }

        test("accepts the fields a later version adds and ignores them") {
            val context = checkNotNull(TraceContext.parse("01-$TRACE-$SPAN-01-later"))
            context.traceparent shouldBe SAMPLED
        }

        test("refuses what breaks the format") {
            listOf(
                "",
                "00-$TRACE-$SPAN-0",
                "00-$TRACE-$SPAN-01-later",
                "ff-$TRACE-$SPAN-01",
                "00-${TRACE.uppercase()}-$SPAN-01",
                "00-$ZERO_TRACE-$SPAN-01",
                "00-$TRACE-0000000000000000-01",
                "00-$TRACE-$SPAN-zz",
                "00-${"z".repeat(TRACE.length)}-$SPAN-01",
                "00-$TRACE-${"z".repeat(SPAN.length)}-01",
                "zz-$TRACE-$SPAN-01",
                "000-$TRACE-$SPAN-01",
                "00-$TRACE$TRACE-$SPAN-01",
                "0x-$TRACE-$SPAN-01",
                "00_${TRACE}_${SPAN}_01",
                "01-$TRACE-$SPAN-01xlater",
            ).forEach { text -> TraceContext.parse(text) shouldBe null }
        }

        test("never accepts text that is not a traceparent and never fails on it") {
            val shape = Regex("[0-9a-f]{2}-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}")
            checkAll(Arb.string(maxSize = 80)) { text ->
                val parsed = TraceContext.parse(traceparent = text, tracestate = text)
                val isShaped = shape.matches(text.take(TRACEPARENT_LENGTH))
                (parsed == null || isShaped) shouldBe true
            }
        }
    }

    context("reading a tracestate") {
        test("keeps a state at the limits") {
            val members = stateOf(Limits.MAX_TRACESTATE_MEMBERS)
            val counted = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = members))
            counted.state shouldBe members
            val longest = stateOfLength(Limits.MAX_TRACESTATE_LENGTH)
            longest.length shouldBe Limits.MAX_TRACESTATE_LENGTH
            val long = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = longest))
            long.state shouldBe longest
        }

        test("drops a state one past its limits or with a broken member, and keeps the trace") {
            listOf(
                stateOf(Limits.MAX_TRACESTATE_MEMBERS + 1),
                stateOfLength(Limits.MAX_TRACESTATE_LENGTH + 1),
                "a=" + "b".repeat(MEMBER_VALUE + 1),
                "Upper=value",
                "key=va,lue=x=y",
                "key",
                "key=,other=1",
            ).forEach { state ->
                val context = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = state))
                context.state shouldBe ""
                context.traceId shouldBe TRACE
            }
        }

        test("drops empty members and the white space around members") {
            val spaced = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = " a=1 ,, b=2\t"))
            spaced.state shouldBe "a=1,b=2"
        }
    }

    context("a new span") {
        test("keeps the trace, the sampling and the state and draws a span that is not zero") {
            val parent = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = STATE))
            val child = parent.child(counting())
            child.traceId shouldBe TRACE
            child.spanId shouldBe "0300000000000000"
            child.isSampled shouldBe true
            child.state shouldBe STATE
        }

        test("starts a trace with ids that are not zero") {
            val root = TraceContext.root(isSampled = false)
            root.traceId.length shouldBe TRACE.length
            root.spanId.length shouldBe SPAN.length
            root.isSampled shouldBe false
            root.state shouldBe ""
            checkNotNull(TraceContext.parse(root.traceparent)) shouldBe root
        }
    }

    context("equality") {
        test("compares every part") {
            val context = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = STATE))
            context shouldBe TraceContext.parse(traceparent = SAMPLED, tracestate = STATE)
            val same = checkNotNull(TraceContext.parse(traceparent = SAMPLED, tracestate = STATE))
            context.hashCode() shouldBe same.hashCode()
            context shouldNotBe TraceContext.parse(SAMPLED)
            context shouldNotBe TraceContext.parse(traceparent = "00-$TRACE-$SPAN-00", tracestate = STATE)
            context shouldNotBe TraceContext.parse(traceparent = "00-$TRACE-00f067aa0ba902b8-01", tracestate = STATE)
            val otherTrace = "00-4bf92f3577b34da6a3ce929d0e0e4737-$SPAN-01"
            context shouldNotBe TraceContext.parse(traceparent = otherTrace, tracestate = STATE)
            context.equals(SAMPLED) shouldBe false
            context.toString() shouldBe "TraceContext($SAMPLED)"
        }
    }

    context("the current trace") {
        test("is the trace in the context of the coroutine") {
            currentTrace() shouldBe null
            val context = checkNotNull(TraceContext.parse(SAMPLED))
            withContext(context) { currentTrace() shouldBe context }
        }
    }
})
