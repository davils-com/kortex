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

import com.davils.kaddon.core.addon.createAddon
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.readText
import com.davils.katalog.core.writeText
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.Impact
import com.davils.kortex.addon.filesystem.internal.MountHealth
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import com.davils.katalog.core.FileSystem as KatalogFileSystem

private const val TEXT: String = "a report"

private val scratch: Scheme = Scheme.of("scratch")

private val report: Path = Path.parse("scratch://report.csv")

class FileSystemTest : FunSpec({
    context("the file system of a service") {
        test("mounts what the DSL of katalog adds and hands itself to the addons that require it") {
            val written = CompletableDeferred<String?>()
            val writing = createAddon(id = "com.acme.writing") {
                val files = requires(FileSystem)
                start {
                    val opened = files.get()
                    val _ = opened.writeText(report, TEXT)
                    written.complete(opened.readText(report).getOrNull())
                }
            }
            val opened = withTestService(
                configure = {
                    kaddon {
                        install(FileSystem) {
                            impact = Impact.Degrading
                            katalog { mount(scratch) { memory() } }
                        }
                        install(writing)
                    }
                },
            ) { tested ->
                written.await() shouldBe TEXT
                val files = checkNotNull(tested.addon(FileSystem))
                files.isClosed shouldBe false
                files
            }
            opened.isClosed shouldBe true
        }

        test("refuses the start when an archive it mounts is missing") {
            val reason = refusalOf {
                install(FileSystem) {
                    katalog {
                        mount(scratch) { memory() }
                        mount(Scheme.of("archive")) { archive(Path.parse("scratch://missing.zip")) }
                    }
                }
            }
            reason shouldBe "The mount archive cannot be opened (NotFound)"
        }

        test("is up while its mounts are reached and down once it is closed") {
            val files = CompletableDeferred<KatalogFileSystem>()
            val health = MountHealth(files)
            withTestService(
                configure = { kaddon { install(FileSystem) { katalog { mount(scratch) { memory() } } } } },
            ) { tested ->
                files.complete(checkNotNull(tested.addon(FileSystem)))
                health.check().status shouldBe HealthStatus.Up
            }
            health.check().status shouldBe HealthStatus.Down
        }
    }
})
