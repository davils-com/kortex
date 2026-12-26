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

package com.davils.kortex.addon.postgres.internal

import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.writeText
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.MigrationsConfiguration
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import com.davils.katalog.core.FileSystem as KatalogFileSystem

private const val MOUNT: String = "schema"
private const val DIRECTORY: String = "ledger"
private const val TOO_MANY: Int = 4_097

private fun described(mount: String?, directory: String = DIRECTORY): MigrationsConfiguration = MigrationsConfiguration(
    mode = MigrationMode.Migrate,
    source = null,
    mount = mount,
    directory = directory,
    steps = emptyList(),
)

private suspend fun written(files: KatalogFileSystem, directory: String, names: List<String>) {
    val at = Path.parse("$MOUNT://$directory")
    val _ = files.createDirectory(at)
    names.forEach { name -> val _ = files.writeText(at.child(name), "select 1") }
}

private suspend fun withFiles(block: suspend (KatalogFileSystem) -> Unit) {
    val provider = memoryProvider()
    withTestService(
        configure = { kaddon { install(FileSystem) { katalog { mount(Scheme.of(MOUNT)) { memory(provider) } } } } },
    ) { service -> block(checkNotNull(service.addon(FileSystem))) }
}

private suspend fun KatalogFileSystem.refusal(described: MigrationsConfiguration): String {
    val refused = shouldThrow<StartRefusedException> { Scripts(this, described).source() }
    return refused.reason
}

class ScriptsTest : FunSpec({
    context("the scripts of a mount") {
        test("are the files that end like one") {
            withFiles { files ->
                written(files, DIRECTORY, listOf("V1__first_table.sql", "V1.1__second.sql", "readme.txt"))
                val source = checkNotNull(Scripts(files, described(MOUNT)).source())
                val descriptions = source.migrations().map { migration -> migration.description }
                descriptions shouldContainExactlyInAnyOrder listOf("first table", "second")
                Scripts(files, described(mount = null)).source() shouldBe null
            }
        }

        test("refuse the start when they cannot be told apart from something else") {
            withFiles { files ->
                files.refusal(described("absent")) shouldContain "which does not exist"
                files.refusal(described(MOUNT)) shouldContain "cannot be read"
                written(files, "named", listOf("first.sql"))
                files.refusal(described(mount = MOUNT, directory = "named")) shouldContain "is not named"
                val _ = files.createDirectory(Path.parse("$MOUNT://nested/V1__directory.sql"))
                files.refusal(described(mount = MOUNT, directory = "nested")) shouldContain "V1__directory.sql"
                written(files, "versioned", listOf("V1..2__twice.sql"))
                files.refusal(described(mount = MOUNT, directory = "versioned")) shouldContain "is not named"
            }
        }

        test("are bounded") {
            withFiles { files ->
                written(files, DIRECTORY, List(TOO_MANY) { number -> "V${number}__step.sql" })
                files.refusal(described(MOUNT)) shouldContain "more than 4096"
            }
        }
    }
})
