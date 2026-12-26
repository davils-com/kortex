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
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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

        test("refuses a patch with a key it does not have or with a value it cannot take over") {
            coroutineScope {
                val patches = MutableStateFlow<RemotePatch?>(patchOf("prot" to TUNED_PORT))
                val tunable = tunable(
                    definition = definition,
                    baseline = baseline,
                    sources = listOf(TuningSource { patches }),
                    scope = this,
                    isApplicable = { model -> model.host == HOST },
                )
                awaitThat { tunable.rejections == 1 }
                patches.value = patchOf("host" to "other.internal", "port" to TUNED_PORT)
                awaitThat { tunable.rejections == 2 }
                tunable.value.value shouldBe baseline
                patches.value = patchOf("port" to TUNED_PORT)
                awaitThat { tunable.value.value.port == TUNED_PORT }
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

    context("a merge patch a source made up") {
        test("never fails, and either applies a valid value or keeps the last one and counts the refusal") {
            checkAll(jsonObjects) { made ->
                val tunable = Tunable(baseline)
                val patch = RemotePatch(patch = made, source = SOURCE, revision = 1L)
                tunable.apply(definition = definition, baseline = baseline, patch = patch, sources = emptyList())
                val isRefused = tunable.rejections == 1
                val isKept = tunable.value.value == baseline
                (!isRefused || isKept).shouldBeTrue()
            }
        }
    }
})

private const val MOST_DEPTH: Int = 3
private const val MOST_MEMBERS: Int = 4
private const val DEEP: Int = 64

private val keys: Arb<String> = Arb.choice(
    Arb.element("host", "port", "password", "tls", SEALED_FIELD),
    Arb.string(0..12),
)

private val leaves: Arb<JsonElement> = Arb.choice(
    Arb.string(0..40).map(::JsonPrimitive),
    Arb.long().map(::JsonPrimitive),
    Arb.double().map(::JsonPrimitive),
    Arb.boolean().map(::JsonPrimitive),
    Arb.constant(JsonNull),
)

private fun elementsOf(depth: Int): Arb<JsonElement> {
    if (depth == 0) return leaves
    val inner = elementsOf(depth - 1)
    val arrays = Arb.list(inner, 0..MOST_MEMBERS).map(::JsonArray)
    val maps = Arb.map(keyArb = keys, valueArb = inner, minSize = 0, maxSize = MOST_MEMBERS)
    val objects = maps.map(::JsonObject)
    return Arb.choice(leaves, arrays, objects)
}

private val nested: Arb<JsonObject> = Arb.int(1..DEEP).map { depth ->
    (1..depth).fold(JsonObject(mapOf("port" to JsonPrimitive(1)))) { inner, _ -> JsonObject(mapOf("tls" to inner)) }
}

private val members: Arb<Map<String, JsonElement>> =
    Arb.map(keyArb = keys, valueArb = elementsOf(MOST_DEPTH), minSize = 0, maxSize = MOST_MEMBERS)

private val jsonObjects: Arb<JsonObject> = Arb.choice(members.map(::JsonObject), nested)
