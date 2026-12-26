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

import com.davils.kaddon.core.HostBuilder
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.writeText
import com.davils.katalog.testing.ProviderSeed
import com.davils.katalog.testing.seed
import com.davils.knot.environment.environment
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.config.fixture.Limited
import com.davils.kortex.addon.config.fixture.LimitsDefinition
import com.davils.kortex.addon.config.fixture.OtherDefinition
import com.davils.kortex.addon.config.fixture.Reader
import com.davils.kortex.addon.config.fixture.TwinDefinition
import com.davils.kortex.addon.config.fixture.limitedBy
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds
import com.davils.katalog.core.FileSystem as KatalogFileSystem

private const val MOUNT: String = "settings"
private const val PHRASE: String = "phrase-for-tests"
private const val MAIN: String = "limits.yaml"
private const val PRODUCTION: String = "limits.production.yaml"
private const val ONE_ORDER: String = "orders: 1"
private const val UNREADABLE: String = "orders: many"
private const val PROFILE: String = "production"
private const val PREFIX: String = "LIMITS"
private const val INDICATOR: String = "config"
private const val DEFAULT_ORDERS: Int = 10
private const val FIVE_ORDERS: Int = 5

private suspend fun written(vararg texts: Pair<String, String>): MemoryProvider {
    val provider = memoryProvider()
    provider.seed(ProviderSeed(files = texts.associate { (name, text) -> name to text.encodeToByteString() }))
    return provider
}

private fun HostBuilder.mounted(provider: MemoryProvider) {
    install(FileSystem) { katalog { mount(Scheme.of(MOUNT)) { memory(provider) } } }
}

private fun pathOf(name: String): Path = Path.parse("$MOUNT://$name")

class ConfigTest : FunSpec({
    context("a configuration of the application") {
        test("comes from its text, its profile and its variables, and follows a change") {
            val texts = written(MAIN to ONE_ORDER, PRODUCTION to "orders: 2")
            withTestService(
                configure = {
                    kaddon {
                        mounted(texts)
                        install(Config) {
                            mount = MOUNT
                            profiles(PROFILE)
                            configuration(LimitsDefinition)
                        }
                    }
                },
            ) { tested ->
                val configs = checkNotNull(tested.addon(Config))
                val limits = checkNotNull(configs.find(LimitsDefinition))
                limits.value.value.orders shouldBe 2
                configs.profiles shouldBe listOf(PROFILE)
                val files: KatalogFileSystem = checkNotNull(tested.addon(FileSystem))
                val _ = files.writeText(pathOf(PRODUCTION), "orders: 5")
                configs.reload()
                limits.value.value.orders shouldBe FIVE_ORDERS
                val _ = files.writeText(pathOf(PRODUCTION), UNREADABLE)
                configs.reload()
                limits.value.value.orders shouldBe FIVE_ORDERS
                limits.isDegraded shouldBe true
            }
        }

        test("is overridden by its variables when it names a prefix and ignores profiles when it says so") {
            val texts = written(MAIN to ONE_ORDER, PRODUCTION to UNREADABLE)
            withTestService(
                configure = {
                    kaddon {
                        mounted(texts)
                        install(Config) {
                            mount = MOUNT
                            profiles(PROFILE)
                            environment = environment { variables(mapOf("LIMITS_ORDERS" to "5")) }
                            configuration(LimitsDefinition) {
                                environmentPrefix = PREFIX
                                isProfiled = false
                            }
                        }
                    }
                },
            ) { tested ->
                val configs = checkNotNull(tested.addon(Config))
                val limits = checkNotNull(configs.find(LimitsDefinition))
                limits.value.value.orders shouldBe FIVE_ORDERS
            }
        }

        test("refuses the start when its text is not valid and never shows it") {
            val texts = written(MAIN to "phrase: $PHRASE")
            val reason = refusalOf {
                mounted(texts)
                install(Config) {
                    mount = MOUNT
                    configuration(LimitsDefinition)
                }
            }
            reason shouldContain "The configuration limits cannot be opened: Invalid"
            reason shouldContain "/phrase"
            reason shouldNotContain PHRASE
        }

        test("starts with its defaults when it may") {
            val texts = written(MAIN to UNREADABLE)
            withTestService(
                configure = {
                    kaddon {
                        mounted(texts)
                        install(Config) {
                            mount = MOUNT
                            configuration(LimitsDefinition) { onInvalid = OnInvalidText.Defaults }
                        }
                    }
                },
            ) { tested ->
                val configs = checkNotNull(tested.addon(Config))
                val limits = checkNotNull(configs.find(LimitsDefinition))
                limits.value.value.orders shouldBe DEFAULT_ORDERS
                limits.isDegraded shouldBe true
            }
        }

        test("refuses the start when its mount does not exist") {
            val reason = refusalOf {
                install(FileSystem)
                install(Config) {
                    mount = MOUNT
                    configuration(LimitsDefinition)
                }
            }
            reason shouldBe "The section config names the mount settings, which does not exist"
        }
    }

    context("a configuration another addon contributes") {
        test("is opened with the service and found by its definition") {
            val texts = written(MAIN to ONE_ORDER)
            withTestService(
                configure = {
                    kaddon {
                        mounted(texts)
                        install(Config) { mount = MOUNT }
                        install(Limited)
                    }
                },
            ) { tested ->
                val opened = checkNotNull(tested.addon(Limited))
                val limits = opened.await()
                limits.value.value.orders shouldBe 1
            }
        }

        test("is opened and closed as its addon is loaded and unloaded") {
            val texts = written(MAIN to ONE_ORDER)
            withTestService(
                configure = {
                    kaddon {
                        mounted(texts)
                        install(Config) { mount = MOUNT }
                    }
                },
            ) { tested ->
                val configs = checkNotNull(tested.addon(Config))
                val loaded = tested.host.load(Limited)
                loaded.failureOrNull() shouldBe null
                val limits = checkNotNull(tested.addon(Limited)).await()
                limits.value.value.orders shouldBe 1
                configs.find(TwinDefinition) shouldBe null
                "$configs" shouldBe "Configs(open=1, profiles=[])"
                val unloaded = tested.host.unload(Limited.id)
                unloaded.failureOrNull() shouldBe null
                eventually(5.seconds) { configs.find(LimitsDefinition) shouldBe null }
            }
        }

        test("degrades the health when it is not valid and never replaces one of the application") {
            val texts = written(MAIN to ONE_ORDER, "other.yaml" to UNREADABLE)
            withTestService(
                configure = {
                    kaddon {
                        mounted(texts)
                        install(Reader)
                        install(Config) {
                            mount = MOUNT
                            configuration(LimitsDefinition)
                        }
                    }
                },
            ) { tested ->
                val contributions = checkNotNull(tested.addon(Reader)).healthIndicators
                val health = contributions.single { found -> found.name == INDICATOR }.indicator
                health.check().status shouldBe HealthStatus.Up
                val _ = tested.host.load(limitedBy(OtherDefinition))
                val broken = checkNotNull(tested.addon(Limited))
                shouldThrow<StartRefusedException> { broken.await() }
                health.check().status shouldBe HealthStatus.Degraded
                val _ = tested.host.unload(Limited.id)
                eventually(5.seconds) { health.check().status shouldBe HealthStatus.Up }
                val _ = tested.host.load(limitedBy(TwinDefinition))
                val twin = checkNotNull(tested.addon(Limited))
                shouldThrow<IllegalStateException> { twin.await() }
                val _ = tested.host.unload(Limited.id)
                checkNotNull(tested.addon(Config)).find(LimitsDefinition)?.isDegraded shouldBe false
            }
        }

        test("refuses the start without a mount, with a broken text and when it is declared twice") {
            val missing = refusalOf {
                install(FileSystem)
                install(Config)
                install(Limited)
            }
            missing shouldContain "The configuration limits needs a mount"
            val broken = written(MAIN to "orders: [")
            refusalOf {
                mounted(broken)
                install(Config) { mount = MOUNT }
                install(Limited)
            } shouldContain "The configuration limits cannot be opened: Corrupt"
            val directory = memoryProvider()
            directory.seed(ProviderSeed(directories = setOf(MAIN)))
            refusalOf {
                mounted(directory)
                install(Config) { mount = MOUNT }
                install(Limited)
            } shouldContain "The configuration limits cannot be opened: Unavailable"
            val texts = written(MAIN to ONE_ORDER)
            refusalOf {
                mounted(texts)
                install(Config) {
                    mount = MOUNT
                    configuration(LimitsDefinition)
                }
                install(Limited)
            } shouldBe "The configuration limits is declared twice"
        }
    }
})
