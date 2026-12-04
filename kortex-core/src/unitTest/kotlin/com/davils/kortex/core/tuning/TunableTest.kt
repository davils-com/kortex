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

package com.davils.kortex.core.tuning

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.kortex.core.configuration.fixture.GatewayModel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val HOST: String = "gateway.internal"
private const val TUNED_PORT: Int = 8443
private const val SOURCE: String = "gateway-tuning"
private const val FILLER: Char = 'x'
private const val FILLER_LENGTH: Int = 8
private const val SEALED_INDEX: Int = 2

private val HIDDEN: String = FILLER.toString().repeat(FILLER_LENGTH)

private val SEALED_FIELD: String = GatewayModel.serializer().descriptor.getElementName(SEALED_INDEX)

private val definition: ConfigDefinition<GatewayModel> = configuration<GatewayModel>("gateway")

private val baseline: GatewayModel = GatewayModel(host = HOST)

private fun patchOf(vararg members: Pair<String, Any>): RemotePatch {
    val values = members.associate { (name, value) ->
        val number = (value as? Int)?.let(::JsonPrimitive)
        name to (number ?: JsonPrimitive(value.toString()))
    }
    return RemotePatch(patch = JsonObject(values), source = SOURCE, revision = 1L)
}

private suspend fun awaitThat(condition: () -> Boolean) {
    withTimeout(5.seconds) {
        while (!condition()) delay(10.milliseconds)
    }
}

class TunableTest : FunSpec({
    context("a tunable section") {
        test("follows every valid patch, keeps the last good value for an invalid one and restores its baseline") {
            coroutineScope {
                val patches = MutableStateFlow<RemotePatch?>(null)
                val tunable = tunable(
                    definition = definition,
                    baseline = baseline,
                    sources = listOf(TuningSource { patches }),
                    scope = this,
                )
                tunable.value.value shouldBe baseline
                patches.value = patchOf("port" to TUNED_PORT)
                awaitThat { tunable.value.value.port == TUNED_PORT }
                patches.value = patchOf("port" to "many")
                awaitThat { tunable.rejections == 1 }
                tunable.value.value.port shouldBe TUNED_PORT
                patches.value = patchOf(SEALED_FIELD to HIDDEN)
                awaitThat { tunable.rejections == 2 }
                patches.value = null
                awaitThat { tunable.value.value == baseline }
                tunable.toString() shouldNotContain HIDDEN
                coroutineContext.cancelChildren()
            }
        }

        test("tells its sources which patch it applied and which it refused") {
            coroutineScope {
                val patches = MutableStateFlow<RemotePatch?>(patchOf("port" to TUNED_PORT))
                val heard = mutableListOf<Boolean>()
                val source = object : TuningSource {
                    override fun patchesOf(section: String) = patches

                    override fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
                        heard += isApplied
                    }
                }
                val quiet = TuningSource { flow { } }
                tunable(definition = definition, baseline = baseline, sources = listOf(source, quiet), scope = this)
                awaitThat { heard.size == 1 }
                patches.value = patchOf("port" to "many")
                awaitThat { heard.size == 2 }
                heard shouldBe listOf(true, false)
                quiet.acknowledge(section = "gateway", patch = patchOf("port" to TUNED_PORT), isApplied = true)
                coroutineContext.cancelChildren()
            }
        }

        test("keeps the last good value once its source breaks, such as when the control plane is gone") {
            coroutineScope {
                val failing = TuningSource {
                    flow {
                        emit(patchOf("port" to TUNED_PORT))
                        delay(20.milliseconds)
                        error("The control plane is gone")
                    }
                }
                val tunable = tunable(
                    definition = definition,
                    baseline = baseline,
                    sources = listOf(failing),
                    scope = this,
                )
                awaitThat { tunable.value.value.port == TUNED_PORT }
                delay(50.milliseconds)
                tunable.value.value.port shouldBe TUNED_PORT
                coroutineContext.cancelChildren()
            }
        }

        test("keeps its baseline when a source fails") {
            coroutineScope {
                val broken = TuningSource { flow { error("broken") } }
                val refusing = TuningSource { error("refused") }
                val tunable = tunable(
                    definition = definition,
                    baseline = baseline,
                    sources = listOf(broken, refusing),
                    scope = this,
                )
                delay(50.milliseconds)
                tunable.value.value shouldBe baseline
                coroutineContext.cancelChildren()
            }
        }
    }

    context("a remote patch") {
        test("names its source and revision but never its values") {
            val patch = patchOf(SEALED_FIELD to HIDDEN)
            patch.toString() shouldBe "RemotePatch($SOURCE@1)"
            patch shouldBe patchOf(SEALED_FIELD to HIDDEN)
            patch.hashCode() shouldBe patchOf(SEALED_FIELD to HIDDEN).hashCode()
            (patch == Any()) shouldBe false
        }
    }
})
