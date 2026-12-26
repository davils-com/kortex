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

package com.davils.kortex.addon.config.internal

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.core.launch.ReloadableSection
import com.davils.kortex.core.launch.SectionReload
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val ID: String = "greeter"
private const val PHRASE: String = "phrase-for-tests"
private const val FIRST: String = "first"
private const val SECOND: String = "second"
private const val CHANGED: String = "Changed(greeter, keys=[greeting])"
private const val RESTART: String = "RestartRequired(greeter)"
private const val OTHER: String = "other"

private fun valuesOf(greeting: String): JsonObject = JsonObject(mapOf("greeting" to JsonPrimitive(greeting)))

private fun currentOf(greeting: String, isRestartNeeded: Boolean = false): SectionReload =
    SectionReload.Current(values = valuesOf(greeting), isRestartNeeded = isRestartNeeded)

private fun filesOf(vararg reloads: SectionReload): SectionFiles {
    val pending = ArrayDeque(reloads.toList())
    val section = ReloadableSection(id = ID, initial = valuesOf(FIRST)) { pending.removeFirst() }
    return SectionFiles(listOf(section))
}

private suspend fun SectionFiles.told(): List<String> = check().map { event -> "$event" }

class SectionFilesTest : FunSpec({
    context("the files of a section") {
        test("patch the section once it listens and are withdrawn once they are as at the start") {
            val files = filesOf(currentOf(FIRST), currentOf(SECOND), currentOf(SECOND), currentOf(FIRST))
            files.patchesOf(ID).first() shouldBe null
            files.told() shouldBe emptyList()
            files.told() shouldBe listOf(CHANGED)
            val patch = checkNotNull(files.patchesOf(ID).first())
            patch.patch shouldBe valuesOf(SECOND)
            patch.revision shouldBe 1L
            files.acknowledge(section = ID, patch = patch, isApplied = true)
            files.told() shouldBe emptyList()
            files.waiting.value shouldBe emptySet()
            files.told() shouldBe emptyList()
            files.patchesOf(ID).first() shouldBe null
        }

        test("wait for the next start when no section listens") {
            val files = filesOf(currentOf(SECOND), currentOf(SECOND), currentOf(FIRST))
            files.told() shouldBe listOf(CHANGED, RESTART)
            files.waiting.value shouldBe setOf(ID)
            files.told() shouldBe emptyList()
            files.told() shouldBe emptyList()
            files.waiting.value shouldBe emptySet()
        }

        test("wait for the next start when the section refuses them or a secret changed") {
            val files = filesOf(currentOf(SECOND), currentOf(SECOND), currentOf(FIRST, isRestartNeeded = true))
            val _ = files.patchesOf(ID).first()
            val _ = files.told()
            val patch = checkNotNull(files.patchesOf(ID).first())
            files.acknowledge(section = ID, patch = patch, isApplied = false)
            files.told() shouldBe listOf(RESTART)
            files.told() shouldBe emptyList()
            files.waiting.value shouldBe setOf(ID)
        }

        test("wait for the next start when a value was removed") {
            val files = filesOf(SectionReload.Current(values = JsonObject(emptyMap()), isRestartNeeded = false))
            files.patchesOf(ID).first() shouldBe null
            files.told() shouldBe listOf("Changed(greeter, keys=[])", RESTART)
            files.patchesOf(ID).first() shouldBe null
        }

        test("reach a section that listens later") {
            val files = filesOf(currentOf(SECOND), currentOf(SECOND))
            files.told() shouldBe listOf(CHANGED, RESTART)
            files.patchesOf(ID).first() shouldBe null
            files.told() shouldBe emptyList()
            files.patchesOf(ID).first()?.patch shouldBe valuesOf(SECOND)
            files.waiting.value shouldBe emptySet()
        }

        test("tell the log what changed and never a value") {
            val files = filesOf(currentOf(PHRASE))
            val logger = RecordingLogger()
            files.check().forEach(logger::log)
            logger.records.map { record -> record.level } shouldBe listOf(LogLevel.Info, LogLevel.Warn)
            logger.records.forEach { record -> "${record.message} ${record.fields}" shouldNotContain PHRASE }
        }

        test("keep the last good values while they are not valid and say so once") {
            val refused = SectionReload.Refused(listOf("/greeting [konfig.type]"))
            val files = filesOf(currentOf(SECOND), refused, refused, currentOf(SECOND))
            val _ = files.patchesOf(ID).first()
            val _ = files.told()
            files.told() shouldBe listOf("Refused(greeter, problems=[/greeting [konfig.type]])")
            files.refused.value shouldBe setOf(ID)
            files.told() shouldBe emptyList()
            files.patchesOf(ID).first()?.patch shouldBe valuesOf(SECOND)
            files.told() shouldBe emptyList()
            files.refused.value shouldBe emptySet()
        }

        test("are refused without the message of what reading them throws") {
            val section = ReloadableSection(id = ID, initial = valuesOf(FIRST)) { error(PHRASE) }
            val events = SectionFiles(listOf(section)).check()
            val logger = RecordingLogger()
            events.forEach(logger::log)
            val record = logger.records.single()
            record.level shouldBe LogLevel.Warn
            "${record.message} ${record.fields}" shouldNotContain PHRASE
        }

        test("say nothing about a section they do not hold") {
            val files = filesOf(currentOf(SECOND))
            files.patchesOf(OTHER).first() shouldBe null
            val _ = files.patchesOf(ID).first()
            val _ = files.told()
            val patch = checkNotNull(files.patchesOf(ID).first())
            files.acknowledge(section = OTHER, patch = patch, isApplied = false)
        }
    }
})
