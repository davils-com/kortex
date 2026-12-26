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

package com.davils.kortex.addon.config

import com.davils.kaddon.core.addon.createAddon
import com.davils.katalog.files.Disk
import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.Right
import com.davils.katalog.files.create
import com.davils.katalog.files.permissions
import com.davils.katalog.files.withTempDirectory
import com.davils.katalog.files.write
import com.davils.kollect.core.health.HealthStatus
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.kore.core.version.SemanticVersion
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.config.fixture.Followed
import com.davils.kortex.addon.config.fixture.Limits
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.filesystem.FileSystemSection
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.core.logging.LoggingModel
import com.davils.kortex.core.logging.LoggingSection
import com.davils.kortex.core.tuning.tunable
import com.davils.kortex.fixture.configuration.yamlOf
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import com.davils.kortex.core.launch.launch as launchService

private const val FILE: String = "application.yaml"
private val START: Duration = 30.seconds
private const val PHRASE: String = "phrase-for-tests"

private val limits: ConfigDefinition<Limits> =
    configuration<Limits>("limits") { policies { onPlaintextSecret = OnPlaintextSecret.Refuse } }

private fun serviceOf(settings: String, level: String, interval: String = "1s"): String = yamlOf(
    "logging: { level: $level }",
    "config: { interval: $interval, mount: settings }",
    "filesystem: { mounts: { settings: { directory: $settings } } }",
)

private suspend fun <T> onDisk(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: suspend (DiskDirectory) -> T,
): T = Disk(dispatcher).withTempDirectory("kortex-config", block)

private suspend fun DiskDirectory.created(name: String): DiskDirectory {
    val directory = directory(name)
    directory.create()
    return directory
}

private suspend fun running(root: DiskDirectory, block: suspend (Followed) -> Unit): Int = coroutineScope {
    val followed = CompletableDeferred<Followed>()
    val arguments = listOf("--config=${root.directory("config").path}", "--secrets=${root.directory("secrets").path}")
    val exit = async {
        launchService(arguments = arguments, scope = this) {
            name = "configured"
            version = SemanticVersion.parse("1.0.0")
            sections(LoggingSection, FileSystemSection, ConfigSection)
            kortex { settings ->
                val watching = createAddon(id = "com.acme.watching") {
                    val configs = requires(Config)
                    val extensions = serviceExtensions()
                    start {
                        val tuned = tunable(
                            definition = LoggingSection.definition,
                            baseline = LoggingModel(level = LogLevel.Info),
                            sources = extensions.get().tuningSources,
                        )
                        val stop = shutdown
                        val level = { tuned.value.value.level }
                        val contributions = extensions.get().healthIndicators
                        val running = Followed(
                            configs = configs.get(),
                            health = contributions.single { found -> found.name == ConfigSection.id }.indicator,
                            level = level,
                            stop = { stop.initiate() },
                        )
                        followed.complete(running)
                    }
                }
                kaddon {
                    install(Logging, settings[LoggingSection])
                    install(FileSystem, settings[FileSystemSection])
                    install(Config, settings[ConfigSection]) {
                        follow(settings = settings, except = setOf(ConfigSection))
                        configuration(limits)
                    }
                    install(watching)
                }
            }
        }
    }
    val _ = launch { followed.completeExceptionally(IllegalStateException(exit.await().errors)) }
    val found = withTimeout(START) { followed.await() }
    block(found)
    found.stop()
    exit.await().code
}

class ConfigFilesTest : FunSpec({
    context("the files of a running service") {
        test("change its log level and its own configuration without a restart") {
            onDisk { root ->
                val service = root.created("config").file(FILE)
                val texts = root.created("settings")
                val secrets = root.created("secrets")
                secrets.file("phrase").write(PHRASE)
                secrets.file("phrase").permissions { owner(Right.Read, Right.Write) }
                service.write(serviceOf(settings = "${texts.path}", level = "Info"))
                texts.file("limits.yaml").write("orders: 1\nphrase: \${file:phrase}")
                val code = running(root) { followed ->
                    val own = checkNotNull(followed.configs.find(limits))
                    own.value.value.orders shouldBe 1
                    checkNotNull(own.value.value.phrase).reveal() shouldBe PHRASE
                    service.write(serviceOf(settings = "${texts.path}", level = "Error"))
                    texts.file("limits.yaml").write("orders: 2\nphrase: \${file:phrase}")
                    eventually(20.seconds) {
                        followed.level() shouldBe LogLevel.Error
                        own.value.value.orders shouldBe 2
                    }
                    service.write("logging: [")
                    eventually(20.seconds) { followed.configs.refused.value shouldContain LoggingSection.id }
                    followed.level() shouldBe LogLevel.Error
                    followed.health.check().status shouldBe HealthStatus.Degraded
                    service.write(serviceOf(settings = "/elsewhere", level = "Info", interval = "2s"))
                    eventually(20.seconds) {
                        followed.configs.refused.value shouldBe emptySet()
                        followed.configs.waiting.value shouldBe setOf("filesystem")
                        followed.level() shouldBe LogLevel.Info
                    }
                }
                code shouldBe 0
            }
        }
    }
})
