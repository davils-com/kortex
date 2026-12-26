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

package com.davils.kortex.addon.filesystem

import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.resolve.Resolution
import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.SerializationException
import kotlin.time.Duration.Companion.seconds

private const val EXPORTS: String = "exports"
private const val DIRECTORY: String = "/var/lib/orders"
private const val SIZE: Long = 1_024L
private const val ENTRIES: Int = 10

private val full: MountModel = MountModel(
    directory = DIRECTORY,
    access = MountAccess.ReadWrite,
    writers = MountWriters.Group,
    maxFileSize = SIZE,
    maxEntries = ENTRIES,
    timeout = 5.seconds,
    isLinkFollowed = false,
    isWatched = true,
    isOwnerOnly = false,
)

private fun mountOf(vararg lines: String): String {
    val indented = lines.joinToString(separator = "\n") { line -> "    $line" }
    return yamlOf("mounts:", "  exports:", indented)
}

class FileSystemModelTest : FunSpec({
    context("the section filesystem") {
        test("keeps its value over a round trip") {
            checkRoundTrips(
                serializer = FileSystemModel.serializer(),
                empty = FileSystemModel(),
                full = FileSystemModel(mapOf(EXPORTS to full, "defaults" to MountModel(DIRECTORY))),
            )
        }

        test("reads a mount and is read-only unless it says otherwise") {
            val text = mountOf("directory: $DIRECTORY", "timeout: 5s")
            val section = FileSystemSection.definition.valueOf(text)
            val mount = section.mounts.getValue(EXPORTS)
            mount shouldBe MountModel(directory = DIRECTORY, timeout = 5.seconds)
            mount.access shouldBe MountAccess.ReadOnly
            mount.writers shouldBe MountWriters.Owner
            mount.isOwnerOnly shouldBe true
        }

        test("refuses a mount without a directory") {
            val text = mountOf("access: ReadWrite")
            val resolution = FileSystemSection.definition.resolutionOf(text)
            resolution.shouldBeInstanceOf<Resolution.Rejected>()
            val format = yamlFormat { }
            shouldThrow<SerializationException> { format.decodeFromString(FileSystemModel.serializer(), text) }
        }

        test("compares its mounts and shows them escaped") {
            val section = FileSystemModel(mapOf(EXPORTS to full))
            section shouldBe FileSystemModel(mapOf(EXPORTS to full))
            section.hashCode() shouldBe FileSystemModel(mapOf(EXPORTS to full)).hashCode()
            section shouldNotBe FileSystemModel()
            (section == Any()) shouldBe false
            (full == Any()) shouldBe false
            full.hashCode() shouldNotBe MountModel(DIRECTORY).hashCode()
            MountModel("/a\nb").toString() shouldContain """directory="/a\nb""""
            section.toString() shouldContain "access=ReadWrite"
        }

        test("refuses what the start would refuse") {
            val check = LimitCheck(
                section = FileSystemSection,
                serializer = FileSystemModel.serializer(),
                materials = MemoryMaterials().materials(),
                builder = ::FileSystemBuilder,
            )
            val directory = "directory: $DIRECTORY"
            check.accepts(mountOf(directory))
            check.accepts(mountOf(directory, "maxFileSize: 1", "maxEntries: 1", "timeout: 1h"))
            check.refuses(mountOf("directory: var/lib"))
            check.refuses(mountOf(directory, "maxFileSize: 0"))
            check.refuses(mountOf(directory, "maxFileSize: 1099511627777"))
            check.refuses(mountOf(directory, "maxEntries: 0"))
            check.refuses(mountOf(directory, "maxEntries: 1000001"))
            check.refuses(mountOf(directory, "timeout: 0s"))
            check.refuses(mountOf(directory, "timeout: 61m"))
            listOf("file", "Exports", "1st", "a:b").forEach { name ->
                check.refuses(yamlOf("mounts:", "  \"$name\":", "    $directory"))
            }
        }
    }

    context("the description of the addon") {
        test("refuses an indicator kollect does not know and lets code replace a mount") {
            val refused = FileSystemBuilder()
            refused.indicator = "File System"
            val codes = refused.validate().errors.map { violation -> violation.code }
            codes shouldBe listOf(ViolationCodes.INVALID_NAME)
            val builder = FileSystemBuilder()
            builder.mount(EXPORTS, full)
            builder.mount(EXPORTS, MountModel(DIRECTORY))
            builder.indicator = "exports_disk"
            val built = builder.build()
            built.mounts shouldBe mapOf(EXPORTS to MountModel(DIRECTORY))
            built.toString() shouldBe
                "FileSystemConfiguration(mounts=[exports], indicator=exports_disk, impact=Critical)"
        }
    }
})
