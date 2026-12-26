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

package com.davils.kortex.core.launch

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.launch.fixture.Greeted
import com.davils.kortex.core.launch.fixture.GreeterSection
import com.davils.kortex.core.launch.fixture.MemoryGround
import com.davils.kortex.core.launch.fixture.SHARED
import com.davils.kortex.core.launch.fixture.greeter
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.krypt.keystore.material.MaterialFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonPrimitive

private const val FILE: String = "config-0://application.yaml"
private const val SEALED: String = "secrets://token"
private const val NAME: String = "token"
private const val PHRASE: String = "phrase-for-tests"
private const val OTHER_PHRASE: String = "another-phrase-for-tests"
private const val SEALED_TOKEN: String = "token: \${file:token}"
private const val FIRST: String = "greeting: first"
private const val PORT: Int = 9000
private const val GREETING: String = "greeting"

private fun testDispatcher(dispatcher: CoroutineDispatcher = Dispatchers.IO): CoroutineDispatcher = dispatcher

private fun greeterOf(vararg lines: String): String {
    val indented = lines.joinToString(separator = "\n") { line -> "  $line" }
    return yamlOf("greeter:", indented)
}

private suspend fun MemoryGround.running(vararg arguments: String, check: suspend (Settings) -> Unit) {
    coroutineScope {
        val greeted = CompletableDeferred<Greeted>()
        val loaded = CompletableDeferred<Settings>()
        val exit = async {
            launch(
                arguments = listOf("--config=/etc/greetings", "--secrets=/run/secrets") + arguments,
                scope = this,
                dispatcher = testDispatcher(),
                ground = this@running,
            ) {
                name = "greetings"
                version = SemanticVersion.parse("1.2.3")
                sections(GreeterSection)
                kortex { settings ->
                    loaded.complete(settings)
                    kaddon { install(greeter(greeted), settings[GreeterSection]) }
                }
            }
        }
        val running = greeted.await()
        check(loaded.await())
        running.shutdown.initiate()
        exit.await().code shouldBe LaunchExit.SUCCESS
    }
}

class ReloadTest : FunSpec({
    context("a section that is read again") {
        test("gives the values of its files in the order of the start and never a secret") {
            val ground = MemoryGround()
            ground.file(path = SEALED, content = PHRASE)
            ground.file(path = FILE, content = greeterOf(FIRST, SEALED_TOKEN))
            ground.running("--set=greeter/port=$PORT") { settings ->
                val section = settings.reloads.single()
                section.id shouldBe "greeter"
                section.toString() shouldBe "ReloadableSection(greeter)"
                section.initial[GREETING] shouldBe JsonPrimitive("first")
                section.initial.toString() shouldNotContain PHRASE
                val same = section.reload().shouldBeInstanceOf<SectionReload.Current>()
                same.values shouldBe section.initial
                same.toString() shouldBe "Current(isRestartNeeded=false)"
                ground.change(path = FILE, content = greeterOf("greeting: second", "port: 1", SEALED_TOKEN))
                val changed = section.reload().shouldBeInstanceOf<SectionReload.Current>()
                changed.values[GREETING] shouldBe JsonPrimitive("second")
                changed.values["port"] shouldBe JsonPrimitive(PORT)
                changed.isRestartNeeded shouldBe false
            }
        }

        test("tells that a secret changed without showing it") {
            val ground = MemoryGround()
            ground.file(path = SEALED, content = PHRASE)
            ground.file(path = FILE, content = greeterOf(SEALED_TOKEN))
            ground.running { settings ->
                ground.change(path = SEALED, content = OTHER_PHRASE)
                val section = settings.reloads.single()
                val changed = section.reload().shouldBeInstanceOf<SectionReload.Current>()
                changed.isRestartNeeded shouldBe true
                changed.values shouldBe section.initial
            }
        }

        test("tells that a value that waits for a restart changed") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf(FIRST))
            ground.running { settings ->
                ground.change(path = FILE, content = greeterOf("greeting: next", "port: 1"))
                val section = settings.reloads.single()
                val changed = section.reload().shouldBeInstanceOf<SectionReload.Current>()
                changed.isRestartNeeded shouldBe true
                changed.values[GREETING] shouldBe JsonPrimitive("next")
                changed.values["port"] shouldBe section.initial["port"]
            }
        }

        test("refuses invalid files with their places and recovers once they are valid") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf(FIRST))
            ground.running { settings ->
                val section = settings.reloads.single()
                ground.change(path = FILE, content = greeterOf("port: $PHRASE"))
                val refused = section.reload().shouldBeInstanceOf<SectionReload.Refused>()
                refused.problems.single() shouldContain "/port"
                refused.toString() shouldNotContain PHRASE
                section.reload().shouldBeInstanceOf<SectionReload.Refused>()
                ground.change(path = FILE, content = greeterOf("greeting: third"))
                val valid = section.reload().shouldBeInstanceOf<SectionReload.Current>()
                valid.values[GREETING] shouldBe JsonPrimitive("third")
            }
        }

        test("cannot be read once the service has ended") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf(FIRST))
            val sections = mutableListOf<ReloadableSection>()
            ground.running { settings -> sections += settings.reloads }
            val section = sections.single()
            val refused = section.reload().shouldBeInstanceOf<SectionReload.Refused>()
            refused.problems shouldBe listOf("cannot be read")
        }

        test("keeps the guardrails of production") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf(FIRST))
            ground.running("--profile=production") { settings ->
                val section = settings.reloads.single()
                ground.change(path = FILE, content = greeterOf("isPlaintext: true"))
                val plain = section.reload().shouldBeInstanceOf<SectionReload.Refused>()
                plain.problems shouldContainExactly listOf("turns TLS off")
                ground.change(path = FILE, content = greeterOf("token: $PHRASE"))
                val exposed = section.reload().shouldBeInstanceOf<SectionReload.Refused>()
                exposed.problems.single() shouldContain "/token"
                exposed.toString() shouldNotContain PHRASE
            }
        }
    }

    context("a secret of the materials") {
        test("is read again while the service runs and refused once others may read it") {
            val ground = MemoryGround()
            ground.file(path = SEALED, content = PHRASE)
            ground.running { settings ->
                val materials = settings.materials
                val read = materials.secret(NAME).getOrNull()
                read?.reveal { characters -> characters.concatToString() } shouldBe PHRASE
                ground.change(path = SEALED, content = OTHER_PHRASE)
                val next = materials.secret(NAME).getOrNull()
                next?.reveal { characters -> characters.concatToString() } shouldBe OTHER_PHRASE
                ground.change(path = SEALED, content = PHRASE, permissions = SHARED)
                materials.secret(NAME).failureOrNull() shouldBe MaterialFailure.Unavailable
                materials.secret("../token").failureOrNull() shouldBe MaterialFailure.Missing
            }
        }
    }
})
