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

package com.davils.kortex.network.client

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.core.tuning.tunable
import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.valueOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.seconds

class ClientsLimitsTest : FunSpec({
    context("the limits of the section clients") {
        test("are the same for the check, for a patch and for the start") {
            val limits = LimitCheck(
                section = ClientsSection,
                serializer = ClientsModel.serializer(),
                materials = MemoryMaterials().materials(),
                builder = ::ClientsBuilder,
            )
            listOf("ejectionFailures: 1", "ejectionFailures: 100", "ejection: 1ms", "ejection: 10m")
                .forEach { text -> limits.accepts(text) }
            val refused = listOf(
                "ejectionFailures: 0",
                "ejectionFailures: 101",
                "ejection: 0s",
                "ejection: -5s",
                "ejection: 601s",
                "ejection: Infinity",
                "timeouts: {connect: 0s}",
            )
            refused.forEach { text -> limits.refuses(text) }
        }

        test("keep the last valid value when a patch crosses them") {
            val baseline = ClientsSection.definition.valueOf("ejection: 30s")
            val refusals = Channel<Boolean>(Channel.UNLIMITED)
            val patches = MutableSharedFlow<RemotePatch?>(replay = 2)
            listOf("ejection" to JsonPrimitive("Infinity"), "ejectionFailures" to JsonPrimitive(0)).forEach { member ->
                val patch = JsonObject(mapOf(member))
                patches.emit(RemotePatch(patch = patch, source = "clients-tuning", revision = 1L))
            }
            val source = object : TuningSource {
                override fun patchesOf(section: String) = patches

                override fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
                    refusals.trySend(!isApplied)
                }
            }
            val tuning = CoroutineScope(currentCoroutineContext() + Job())
            val tunable = tunable(
                definition = ClientsSection.definition,
                baseline = baseline,
                sources = listOf(source),
                scope = tuning,
            )
            withTimeout(20.seconds) { List(2) { refusals.receive() } } shouldBe listOf(true, true)
            tuning.cancel()
            tunable.value.value.ejection shouldBe 30.seconds
        }
    }
})
