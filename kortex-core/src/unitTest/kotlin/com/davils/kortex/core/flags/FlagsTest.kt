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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.flags

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.flags.fixture.CHECKOUT
import com.davils.kortex.core.flags.fixture.INSTANCE
import com.davils.kortex.core.flags.fixture.VERSION
import com.davils.kortex.core.flags.fixture.ZONE
import com.davils.kortex.core.flags.fixture.definitionOf
import com.davils.kortex.core.flags.fixture.feeding
import com.davils.kortex.core.flags.fixture.here
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SUBJECT: String = "user-42"
private const val ON: String = "true"
private const val SUBJECTS: Int = 2_000
private const val HALF: Int = 5_000
private const val SLACK: Int = 200
private const val LIMIT: Int = 42
private const val COLOUR: String = "colour"
private const val RED: String = "red"
private const val GREEN: String = "green"
private const val BLUE: String = "blue"
private const val HIDDEN_VALUE: String = "hidden-variant"

private val checkout: Flag<Boolean> = Flag.bool(CHECKOUT, default = false)

private fun evaluatorWith(vararg definitions: FlagDefinition): FlagEvaluator {
    val evaluator = FlagEvaluator(here)
    evaluator.update(definitions.toList())
    return evaluator
}

class FlagsTest : FunSpec({
    context("a flag") {
        test("reads the values of its kind and refuses a wrong name, default or number of variants") {
            Flag.bool(CHECKOUT, default = false).read(ON) shouldBe true
            Flag.bool(CHECKOUT, default = false).read("yes") shouldBe null
            Flag.int("limit", default = 1).read(LIMIT.toString()) shouldBe LIMIT
            Flag.text("greeting", default = "hello").read("hi") shouldBe "hi"
            val colour = Flag.variant(COLOUR, default = RED, variants = setOf(RED, BLUE))
            colour.read(BLUE) shouldBe BLUE
            colour.read(GREEN) shouldBe null
            colour.toString() shouldBe "Flag($COLOUR)"
            shouldThrow<IllegalArgumentException> { Flag.bool("Not A Label", default = false) }
            shouldThrow<IllegalArgumentException> { Flag.variant(COLOUR, default = GREEN, variants = setOf(RED)) }
            val many = (0..Flag.MAX_VARIANTS).map { index -> "v$index" }.toSet()
            shouldThrow<IllegalArgumentException> { Flag.variant(COLOUR, default = "v0", variants = many) }
        }
    }

    context("the evaluator") {
        test("takes the first rule that names the place, the fallback, and else the default of the flag") {
            evaluatorWith().valueOf(checkout) shouldBe false
            val placed = definitionOf(
                FlagRule(value = "false", zones = setOf("zone-b")),
                FlagRule(value = ON, versions = setOf(VERSION), zones = setOf(ZONE)),
            )
            evaluatorWith(placed).valueOf(checkout) shouldBe true
            val elsewhere = definitionOf(
                FlagRule(value = ON, cells = setOf("cell-b")),
                FlagRule(value = ON, regions = setOf("eu")),
                fallback = ON,
            )
            evaluatorWith(elsewhere).valueOf(checkout) shouldBe true
            val otherCell = definitionOf(FlagRule(value = ON, cells = setOf("cell-b")))
            evaluatorWith(otherCell).valueOf(checkout) shouldBe false
            evaluatorWith(
                definitionOf(FlagRule(value = ON, versions = setOf("9.9.9"))),
            ).valueOf(checkout) shouldBe false
            val placedElsewhere = definitionOf(FlagRule(value = ON, regions = setOf("eu")), fallback = "false")
            evaluatorWith(placedElsewhere).valueOf(checkout) shouldBe false
        }

        test("draws shares by instance or by subject and never draws an evaluation without a subject") {
            evaluatorWith(definitionOf(FlagRule(value = ON, basisPoints = 0))).valueOf(checkout) shouldBe false
            evaluatorWith(definitionOf(FlagRule(value = ON))).valueOf(checkout) shouldBe true
            val bySubject = evaluatorWith(definitionOf(FlagRule(value = ON, bucket = FlagBucket.Subject)))
            bySubject.valueOf(checkout) shouldBe false
            bySubject.valueOf(checkout, SUBJECT) shouldBe true
            val half = evaluatorWith(
                definitionOf(FlagRule(value = ON, basisPoints = HALF, bucket = FlagBucket.Subject)),
            )
            val drawn = (0 until SUBJECTS).count { index -> half.valueOf(checkout, "user-$index") }
            drawn shouldBeInRange SUBJECTS / 2 - SLACK..SUBJECTS / 2 + SLACK
            half.valueOf(checkout, SUBJECT) shouldBe half.valueOf(checkout, SUBJECT)
        }

        test("counts what it evaluated and the values it could not read, and holds at most its limit of flags") {
            val evaluator = evaluatorWith(definitionOf(FlagRule(value = "maybe")))
            evaluator.valueOf(checkout) shouldBe false
            evaluator.evaluations shouldBe 1L
            evaluator.errors shouldBe 1L
            evaluator.toString() shouldBe "FlagEvaluator(1 flags)"
            val many = (0..FlagEvaluator.MAX_FLAGS).map { index ->
                FlagDefinition(name = "flag-$index", salt = "s", rules = emptyList())
            }
            evaluator.update(many)
            evaluator.toString() shouldBe "FlagEvaluator(${FlagEvaluator.MAX_FLAGS} flags)"
        }
    }

    context("a bucket") {
        test("is drawn the same for the same key and always lies below the full share") {
            checkAll(Arb.string(), Arb.string()) { salt, key ->
                val bucket = bucketOf(salt = salt, key = key)
                bucket shouldBeInRange 0..<FlagRule.FULL
                bucketOf(salt = salt, key = key) shouldBe bucket
            }
        }
    }

    context("the values of the model") {
        test("compare by their facts and never show a value or a subject") {
            val context = here.about(SUBJECT)
            context shouldBe here.about(SUBJECT)
            context.hashCode() shouldBe here.about(SUBJECT).hashCode()
            (context == Any()) shouldBe false
            context.toString() shouldNotContain SUBJECT
            val rule = FlagRule(value = HIDDEN_VALUE)
            rule shouldBe FlagRule(value = HIDDEN_VALUE)
            rule.hashCode() shouldBe FlagRule(value = HIDDEN_VALUE).hashCode()
            (rule == Any()) shouldBe false
            rule.toString() shouldNotContain HIDDEN_VALUE
            val definition = definitionOf(rule, fallback = HIDDEN_VALUE)
            definition shouldBe definitionOf(rule, fallback = HIDDEN_VALUE)
            definition.hashCode() shouldBe definitionOf(rule, fallback = HIDDEN_VALUE).hashCode()
            (definition == Any()) shouldBe false
            definition.toString() shouldNotContain HIDDEN_VALUE
        }
    }

    context("the addon") {
        test("evaluates in the identity and place of the service against what its sources delivered last") {
            val feed = MutableStateFlow<Collection<FlagDefinition>>(emptyList())
            withTestService(configure = {
                kaddon {
                    install(Flags) {
                        cell = "cell-a"
                        region = "eu"
                        zone = ZONE
                    }
                    install(feeding(feed))
                }
            }) { tested ->
                val evaluator = checkNotNull(tested.addon(Flags))
                evaluator.context.zone shouldBe ZONE
                evaluator.valueOf(checkout) shouldBe false
                feed.value = listOf(definitionOf(FlagRule(value = ON, regions = setOf("eu"))))
                withTimeout(20.seconds) {
                    while (!evaluator.valueOf(checkout)) delay(10.milliseconds)
                }
                evaluator.context.instance shouldBe evaluator.context.instance
            }
        }

        test("refuses a place that is not a label") {
            val builder = FlagsBuilder()
            builder.zone = "Zone A"
            builder.cell = "-cell"
            builder.region = "eu"
            val errors = builder.validate().errors
            val refused = errors.map { violation -> violation.path.toString() }
            refused shouldContainExactly listOf("cell", "zone")
            val placed = FlagsBuilder()
            placed.cell = "cell-a"
            placed.region = "eu"
            placed.zone = ZONE
            val configured = placed.build()
            configured.toString() shouldBe "FlagsConfiguration(cell=cell-a, region=eu, zone=$ZONE)"
            FlagContext(
                instance = INSTANCE,
                version = VERSION,
            ).toString() shouldBe "FlagContext($INSTANCE, version=$VERSION, zone=)"
            val empty = FlagsBuilder().build()
            empty.toString() shouldBe "FlagsConfiguration(cell=, region=, zone=)"
            INSTANCE.isNotEmpty() shouldBe true
        }
    }
})
