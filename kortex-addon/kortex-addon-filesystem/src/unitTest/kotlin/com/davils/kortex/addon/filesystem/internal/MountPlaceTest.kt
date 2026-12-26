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

package com.davils.kortex.addon.filesystem.internal

import com.davils.kaddon.testing.RecordingLogger
import com.davils.katalog.files.FilePath
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.filesystem.MountWriters
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith

private const val PRIVATE: Int = 0x1C0
private const val GROUP_WRITABLE: Int = 0x1F8
private const val WORLD_WRITABLE: Int = 0x1FF
private const val NONE: String = ""
private const val DATA: String = "/srv/data"

private fun placeOf(
    directory: String? = DATA,
    mode: Int? = PRIVATE,
    isReachable: Boolean = true,
    isAlterable: Boolean = true,
    isWritable: Boolean = false,
): MountPlace = MountPlace(
    name = directory.orEmpty().substringAfterLast('/'),
    real = directory?.let(FilePath::parse),
    mode = mode,
    isReachable = isReachable,
    isAlterable = isAlterable,
    isWritable = isWritable,
    isLeaving = false,
)

private fun MountPlace.problem(
    writers: MountWriters = MountWriters.Owner,
    guarded: List<String> = emptyList(),
    others: List<MountPlace> = emptyList(),
): String {
    val directories = guarded.map(FilePath::parse)
    return problemOf(writers = writers, guarded = directories, others = others).orEmpty()
}

class MountPlaceTest : FunSpec({
    context("the directory of a mount") {
        test("is taken when only its owner writes to it") {
            placeOf().problem() shouldBe NONE
            placeOf(isWritable = true).problem() shouldBe NONE
            placeOf(isAlterable = false).problem() shouldBe NONE
        }

        test("is refused when it is missing, unreadable or cannot be written") {
            placeOf(directory = null).problem() shouldEndWith "is missing"
            placeOf(isReachable = false).problem() shouldEndWith "cannot be read by the service"
            val sealed = placeOf(isAlterable = false, isWritable = true)
            sealed.problem() shouldEndWith "cannot be written by the service"
        }

        test("is refused when more may write to it than its mount expects") {
            val group = placeOf(mode = GROUP_WRITABLE)
            group.problem() shouldEndWith "by its group"
            group.problem(MountWriters.Group) shouldBe NONE
            val world = placeOf(mode = WORLD_WRITABLE)
            world.problem() shouldEndWith "by everyone"
            world.problem(MountWriters.Group) shouldEndWith "by everyone"
            world.problem(MountWriters.Everyone) shouldBe NONE
        }

        test("is refused when it holds the key material or lies in it, and not next to it") {
            val message = "reaches the key material of the service"
            listOf(DATA, "/srv", "/srv/data/keys").forEach { secrets ->
                placeOf().problem(guarded = listOf(secrets)) shouldEndWith message
            }
            placeOf().problem(guarded = listOf("/srv/data-keys", "/srv/dat")) shouldBe NONE
        }

        test("is refused inside another one while one of them may be written") {
            val outer = placeOf(isWritable = true)
            val inner = placeOf(directory = "/srv/data/inner")
            inner.problem(others = listOf(outer, inner)) shouldEndWith "one of them may be written"
            outer.problem(others = listOf(outer, inner)) shouldBe NONE
            inner.problem(others = listOf(placeOf(), inner)) shouldBe NONE
            inner.problem(others = listOf(placeOf(directory = null, isWritable = true))) shouldBe NONE
        }

        test("is reported when the system does not tell who may write to it") {
            val unknown = placeOf(mode = null)
            unknown.problem() shouldBe NONE
            placeOf().event shouldBe null
            val event = checkNotNull(unknown.event)
            event.toString() shouldBe "WritersUnknown(data)"
            val logger = RecordingLogger()
            logger.log(event)
            val record = logger.records.single()
            record.level shouldBe LogLevel.Warn
            "${record.fields["mount"]}" shouldBe "\"data\""
        }
    }
})
