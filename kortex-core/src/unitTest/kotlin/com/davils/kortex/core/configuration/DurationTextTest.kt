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

package com.davils.kortex.core.configuration

import com.davils.kaml.serialization.yamlFormat
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TOO_LONG: Int = 65

private val format = yamlFormat { }

private val durations = ListSerializer(DurationText)

private fun durationsOf(text: String): List<Duration> = format.decodeFromString(durations, text)

class DurationTextTest : FunSpec({
    context("a duration of a configuration") {
        test("is read in the short and in the ISO form and written in the short one") {
            durationsOf("[5s, 1m 30s, 250ms, PT5S]") shouldBe
                listOf(5.seconds, 1.minutes + 30.seconds, 250.milliseconds, 5.seconds)
            val written = format.encodeToString(durations, listOf(1.minutes + 30.seconds))
            written.trim() shouldBe "- 1m 30s"
        }

        test("refuses a text that is no duration or too long to be one") {
            shouldThrow<SerializationException> { durationsOf("[soon]") }
            shouldThrow<SerializationException> { durationsOf("[${"1".repeat(TOO_LONG)}s]") }
            DurationText.descriptor.serialName shouldBe "com.davils.kortex.core.configuration.Duration"
        }
    }
})
