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

package com.davils.kortex.core.tuning

import com.davils.kaddon.core.addon.createAddon
import com.davils.konfetti.core.publish.Emitter
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.validated
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.configuration.fixture.GatewayModel
import com.davils.kortex.core.configuration.internal.fixture.Partner
import com.davils.kortex.core.configuration.internal.fixture.Partners
import com.davils.kortex.core.tuning.fixture.Breaking
import com.davils.kortex.core.tuning.fixture.Paired
import com.davils.kortex.core.tuning.fixture.Tuned
import com.davils.kortex.core.tuning.internal.PatchLayer
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val HOST: String = "gateway.internal"
private const val OTHER_HOST: String = "other.internal"
private const val LOWER: Int = 15
private const val UPPER: Int = 20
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

private fun jsonOf(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private suspend fun awaitThat(condition: () -> Boolean) {
    withTimeout(20.seconds) {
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

        test("refuses a patch that removes a secret, alone or with the entry that holds it") {
            val partners = configuration<Partners>("partners")
            val sealed = Partners(
                signingKey = Secret(HIDDEN),
                byName = mapOf("acme" to Partner(name = "acme", key = Secret(HIDDEN))),
            )
            val tunable = Tunable(sealed)
            val removing = listOf("""{"signingKey":null}""", """{"byName":{"acme":null}}""", """{"byName":null}""")
            removing.forEachIndexed { index, text ->
                val patch = RemotePatch(patch = jsonOf(text), source = SOURCE, revision = 1L)
                tunable.apply(definition = partners, baseline = sealed, patch = patch)
                tunable.rejections shouldBe index + 1
                tunable.value.value shouldBe sealed
            }
            val harmless = RemotePatch(patch = jsonOf("""{"retries":5}"""), source = SOURCE, revision = 2L)
            tunable.apply(definition = partners, baseline = sealed, patch = harmless)
            tunable.value.value shouldBe sealed.copy(retries = 5)
        }

        test("refuses a patch whose check itself fails, and keeps its value") {
            val breaking = configuration<Breaking>("breaking") { validated() }
            val tunable = Tunable(Breaking())
            val patch = patchOf("limit" to Breaking.BROKEN)
            tunable.apply(definition = breaking, baseline = Breaking(), patch = patch)
            tunable.rejections shouldBe 1
            tunable.value.value.limit shouldBe Breaking().limit
        }

        test("reports a refused patch of an addon with its places and never with a value") {
            val patches = MutableStateFlow<RemotePatch?>(null)
            val refused = CompletableDeferred<TuningEvent>()
            val tuned = createAddon(id = "com.acme.tuned") {
                start {
                    Emitter(events, TuningEvent.TOPIC)
                    val topic = events[TuningEvent.TOPIC]
                    topic.consume(name = "refusals") { handle { envelope -> refused.complete(envelope.payload) } }
                    tunable(definition = definition, baseline = baseline, sources = listOf(TuningSource { patches }))
                }
            }
            withTestService(configure = { kaddon { install(tuned) } }) { tested ->
                patches.value = patchOf("port" to HIDDEN)
                val event = withTimeout(20.seconds) { refused.await() }
                event.toString() shouldContain """PatchRefused(gateway, $SOURCE@1, problems=["/port""""
                event.toString() shouldNotContain HIDDEN
                checkNotNull(tested.addon(tuned)).rejections shouldBe 1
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

        test("lays the patches of its sources over each other, and none undoes what another one set") {
            coroutineScope {
                val low = Tuned()
                val high = Tuned()
                val tunable = tunable(
                    definition = definition,
                    baseline = baseline,
                    sources = listOf(low, high),
                    scope = this,
                )
                high.patches.value = patchOf("port" to TUNED_PORT)
                awaitThat { tunable.value.value.port == TUNED_PORT }
                low.patches.value = patchOf("port" to 1, "host" to OTHER_HOST)
                awaitThat { tunable.value.value == GatewayModel(host = OTHER_HOST, port = TUNED_PORT) }
                low.patches.value = patchOf("port" to "many")
                awaitThat { tunable.rejections == 1 }
                tunable.value.value shouldBe GatewayModel(host = OTHER_HOST, port = TUNED_PORT)
                awaitThat { low.heard.size == 2 }
                high.patches.value = null
                awaitThat { tunable.value.value == GatewayModel(host = OTHER_HOST, port = 1) }
                low.patches.value = null
                awaitThat { tunable.value.value == baseline }
                low.heard shouldBe listOf(true, false)
                high.heard shouldBe listOf(true)
                coroutineContext.cancelChildren()
            }
        }

        test("keeps its value when what is left without a withdrawn patch is not valid") {
            val paired = configuration<Paired>("paired") { validated() }
            val tunable = Tunable(Paired())
            val first = PatchLayer(position = 0, source = null)
            val second = PatchLayer(position = 1, source = null)
            tunable.apply(definition = paired, baseline = Paired(), patch = patchOf("upper" to UPPER), layer = first)
            tunable.apply(definition = paired, baseline = Paired(), patch = patchOf("lower" to LOWER), layer = second)
            tunable.value.value shouldBe Paired(lower = LOWER, upper = UPPER)
            tunable.apply(definition = paired, baseline = Paired(), patch = null, layer = first)
            tunable.rejections shouldBe 1
            tunable.value.value shouldBe Paired(lower = LOWER, upper = UPPER)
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
                patches.value = patchOf("host" to OTHER_HOST, "port" to TUNED_PORT)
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
                tunable.apply(definition = definition, baseline = baseline, patch = patch)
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
