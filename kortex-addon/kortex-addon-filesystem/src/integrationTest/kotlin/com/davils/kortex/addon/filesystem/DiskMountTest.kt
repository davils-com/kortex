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

import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.readText
import com.davils.katalog.core.writeText
import com.davils.katalog.directories.HostPath
import com.davils.katalog.files.Disk
import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.Right
import com.davils.katalog.files.create
import com.davils.katalog.files.deleteRecursively
import com.davils.katalog.files.info
import com.davils.katalog.files.permissions
import com.davils.katalog.files.readText
import com.davils.katalog.files.withTempDirectory
import com.davils.katalog.files.write
import com.davils.katalog.local.SymbolicLinkPolicy
import com.davils.katalog.local.local
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.filesystem.internal.MountHealth
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.testing.withTestService
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.primitive.Crypto
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.time.Duration.Companion.seconds
import com.davils.katalog.core.FileSystem as KatalogFileSystem

private const val DATA: String = "data"
private const val OTHER: String = "other"
private const val TEXT: String = "a report"
private const val BREACH: String = "An operation tried to leave its mount"
private const val MISSING: String = "is missing"
private const val GROUP: String = "by its group"
private const val REPORT: String = "report.csv"

private val report: Path = Path.parse("data://report.csv")

private val DiskDirectory.text: String get() = path.toString()

private suspend fun <T> onDisk(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: suspend (DiskDirectory) -> T,
): T = Disk(dispatcher).withTempDirectory("kortex-filesystem", block)

private suspend fun DiskDirectory.created(name: String): DiskDirectory {
    val directory = directory(name)
    directory.create()
    return directory
}

private fun readWrite(directory: DiskDirectory, writers: MountWriters = MountWriters.Owner): MountModel =
    MountModel(directory = directory.text, access = MountAccess.ReadWrite, writers = writers)

private suspend fun <T> mounted(vararg mounts: Pair<String, MountModel>, block: suspend (KatalogFileSystem) -> T): T =
    withTestService(
        configure = {
            kaddon { install(FileSystem) { mounts.forEach { (name, mount) -> mount(name, mount) } } }
        },
    ) { tested -> block(checkNotNull(tested.addon(FileSystem))) }

private suspend fun refused(reason: String, configure: FileSystemBuilder.() -> Unit) {
    refusalOf { install(FileSystem, configure = configure) } shouldContain reason
}

private suspend fun configured(model: FileSystemModel, secrets: DiskDirectory): Configured<FileSystemBuilder> {
    val materials = Materials(
        crypto = Crypto(),
        source = { _, _ -> MaterialRead.Missing },
        directory = secrets.text,
    )
    return checkNotNull(FileSystemSection.prepare(model, materials).getOrNull())
}

class DiskMountTest : FunSpec({
    context("a directory of the disk") {
        test("is read and never written unless its mount says so") {
            onDisk { root ->
                val data = root.created(DATA)
                data.file(REPORT).write(TEXT)
                mounted(DATA to MountModel(data.text)) { files ->
                    files.readText(report).getOrNull() shouldBe TEXT
                    files.writeText(report, OTHER).shouldBeInstanceOf<FileResult.Failure>()
                }
                data.file(REPORT).readText() shouldBe TEXT
            }
        }

        test("keeps what the service writes to its owner") {
            onDisk { root ->
                val data = root.created(DATA)
                mounted(DATA to readWrite(data)) { files ->
                    files.writeText(report, TEXT).getOrNull() shouldNotBe null
                }
                val permissions = data.file(REPORT).info().permissions
                permissions?.toString() shouldBe "rw-------"
            }
        }

        test("never lets a path or a link leave it") {
            onDisk { root ->
                val data = root.created(DATA)
                root.file("secret.txt").write(TEXT)
                data.link("escape").create(root.file("secret.txt").path)
                data.file(REPORT).write(TEXT)
                data.link("inside").create(data.file(REPORT).path)
                val unlinked = MountModel(data.text, isLinkFollowed = false)
                mounted(DATA to MountModel(data.text), OTHER to unlinked) { files ->
                    val escaping = files.readText(Path.parse("data://escape")).shouldBeInstanceOf<FileResult.Failure>()
                    escaping.failure shouldBe FileFailure.ConfinementBreach
                    files.readText(Path.parse("data://inside")).getOrNull() shouldBe TEXT
                    files.readText(Path.parse("other://inside")).getOrNull() shouldBe null
                    val above = Path.parseOrNull("data://../secret.txt")
                    above?.let { path -> files.readText(path).getOrNull() } shouldBe null
                }
            }
        }

        test("logs a write through a link that leaves it as a warning") {
            onDisk { root ->
                val data = root.created(DATA)
                data.link("escape").create(root.path)
                val sink = CapturingSink()
                withTestService(
                    configure = {
                        kaddon {
                            install(Logging) { kheck { sink("memory", sink) } }
                            install(FileSystem) { mount(DATA, readWrite(data)) }
                        }
                    },
                ) { tested ->
                    val files = checkNotNull(tested.addon(FileSystem))
                    val written = files.writeText(Path.parse("data://escape/$REPORT"), OTHER)
                    val refused = written.shouldBeInstanceOf<FileResult.Failure>()
                    refused.failure shouldBe FileFailure.ConfinementBreach
                    eventually(5.seconds) {
                        val warnings = sink.records.filter { record -> record.level == LogLevel.Warn }
                        warnings.map { record -> record.message } shouldContain BREACH
                    }
                }
            }
        }

        test("bounds what is read") {
            onDisk { root ->
                val data = root.created(DATA)
                data.file("fitting").write("1234")
                data.file("large").write("12345")
                mounted(DATA to MountModel(data.text, maxFileSize = 4L)) { files ->
                    files.readText(Path.parse("data://fitting")).getOrNull() shouldBe "1234"
                    files.readText(Path.parse("data://large")).shouldBeInstanceOf<FileResult.Failure>()
                }
            }
        }

        test("makes the service unready once it is gone") {
            onDisk { root ->
                val data = root.created(DATA)
                mounted(DATA to MountModel(data.text)) { files ->
                    val health = MountHealth(CompletableDeferred(files))
                    health.check().status shouldBe HealthStatus.Up
                    data.deleteRecursively()
                    health.check().status shouldBe HealthStatus.Down
                }
            }
        }
    }

    context("the start") {
        test("refuses a directory that is missing or is none") {
            onDisk { root ->
                root.file(REPORT).write(TEXT)
                refused(MISSING) { mount(DATA, MountModel("${root.text}/missing")) }
                refused(MISSING) { mount(DATA, MountModel("${root.text}/$REPORT")) }
            }
        }

        test("refuses a directory more may write to than its mount expects") {
            onDisk { root ->
                val data = root.created(DATA)
                data.permissions {
                    owner(Right.Read, Right.Write, Right.Execute)
                    group(Right.Read, Right.Write, Right.Execute)
                }
                refused(GROUP) { mount(DATA, MountModel(data.text)) }
                refused(GROUP) {
                    katalog { mount(Scheme.of(DATA)) { local { this.root = HostPath.parse(data.text) } } }
                }
                mounted(DATA to readWrite(data, MountWriters.Group)) { files -> files.mounts.size shouldBe 1 }
                data.permissions {
                    owner(Right.Read, Right.Write, Right.Execute)
                    group(Right.Read, Right.Write, Right.Execute)
                    others(Right.Read, Right.Write, Right.Execute)
                }
                refused("by everyone") { mount(DATA, readWrite(data, MountWriters.Group)) }
                mounted(DATA to readWrite(data, MountWriters.Everyone)) { files -> files.mounts.size shouldBe 1 }
            }
        }

        test("refuses a directory the service cannot read or write") {
            onDisk { root ->
                val data = root.created(DATA)
                data.permissions { owner(Right.Read, Right.Execute) }
                mounted(DATA to MountModel(data.text)) { files -> files.mounts.size shouldBe 1 }
                refused("cannot be written") { mount(DATA, readWrite(data)) }
                data.permissions { owner(Right.Write) }
                refused("cannot be read") { mount(DATA, MountModel(data.text)) }
                data.permissions { owner(Right.Read, Right.Write, Right.Execute) }
            }
        }

        test("refuses links that may leave a mount") {
            onDisk { root ->
                val data = root.created(DATA)
                refused("links that may leave") {
                    katalog {
                        mount(Scheme.of(DATA)) {
                            local {
                                this.root = HostPath.parse(data.text)
                                symbolicLinks = SymbolicLinkPolicy.Follow
                            }
                        }
                    }
                }
            }
        }

        test("refuses a directory inside another one while one of them may be written") {
            onDisk { root ->
                val data = root.created(DATA)
                val inner = data.created(OTHER)
                refused("lies in the one of") {
                    mount(DATA, readWrite(data))
                    mount(OTHER, MountModel(inner.text))
                }
                mounted(DATA to MountModel(data.text), OTHER to MountModel(inner.text)) { files ->
                    files.mounts.size shouldBe 2
                }
            }
        }

        test("refuses a directory that reaches the key material, also behind a link") {
            onDisk { root ->
                val secrets = root.created("secrets")
                val data = root.created(DATA)
                root.link("alias").create(secrets.path)
                listOf(secrets.text, root.text, "${root.text}/alias").forEach { directory ->
                    val model = FileSystemModel(mapOf(DATA to MountModel(directory)))
                    val prepared = configured(model, secrets)
                    val reason = refusalOf { install(FileSystem, prepared) }
                    reason shouldContain "reaches the key material"
                }
                val prepared = configured(FileSystemModel(mapOf(DATA to MountModel(data.text))), secrets)
                prepared.toString() shouldNotContain data.text
                withTestService(configure = { kaddon { install(FileSystem, prepared) } }) { tested ->
                    val files = checkNotNull(tested.addon(FileSystem))
                    files.mounts.size shouldBe 1
                }
            }
        }
    }
})
