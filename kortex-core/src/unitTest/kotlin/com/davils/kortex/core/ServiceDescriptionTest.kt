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

package com.davils.kortex.core

import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.fixture.Greeting
import com.davils.kortex.core.fixture.GreetingBuilder
import com.davils.kortex.core.fixture.testDispatcher
import com.davils.kortex.core.fixture.testService
import com.davils.kortex.core.fixture.withScope
import com.davils.kortex.core.plugin.ContributionKey
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe

private const val BASE: String = "base"
private const val NEEDY: String = "needy"
private const val GREETER: String = "greeter"
private const val CYCLE_A: String = "cycle-a"
private const val CYCLE_B: String = "cycle-b"

private val Base = createPlugin<String>(name = BASE) { start { BASE } }

private val Needy = createPlugin<String>(name = NEEDY) {
    val base = requires(Base)
    start { NEEDY + base.get() }
}

private val Greeter = createPlugin(name = GREETER, configuration = ::GreetingBuilder) { start { configuration.text } }

private val CycleA: Plugin<*, *, String> = createPlugin<String>(name = CYCLE_A) {
    requires(CycleB)
    start { CYCLE_A }
}

private val CycleB: Plugin<*, *, String> = createPlugin<String>(name = CYCLE_B) {
    requires(CycleA)
    start { CYCLE_B }
}

private val Selfish: Plugin<*, *, String> = createPlugin<String>(name = "selfish") {
    requires(Selfish)
    start { "selfish" }
}

private val Startless = createPlugin<String>(name = "startless") { }

private val Twice = createPlugin<String>(name = "twice") {
    start { "first" }
    start { "second" }
}

private val Throwing = createPlugin<String>(name = "throwing") { error("broken setup") }

private val Eager = createPlugin<String>(name = "eager") {
    val base = requires(Base)
    base.get()
    start { "eager" }
}

private val Impatient = createPlugin<String>(name = "impatient") {
    collect(ContributionKey<String>("words")).all()
    start { "impatient" }
}

private fun refusalsOf(configure: ServiceBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val instance = UuidV7.random()
    val builder = ServiceBuilder(instance)
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

private fun ServiceBuilder.identified() {
    identity {
        name = "orders"
        version = "1.4.0"
    }
}

class ServiceDescriptionTest : FunSpec({
    context("the identity") {
        test("is required") {
            refusalsOf { install(Base) } shouldBe listOf("identity" to ViolationCodes.MISSING_IDENTITY)
        }

        test("reports its own problems instead of a missing identity") {
            val refusals = refusalsOf {
                identity {
                    name = "Bad"
                    version = "1.0.0"
                }
            }
            refusals shouldBe listOf("identity.name" to ViolationCodes.INVALID_NAME)
        }
    }

    context("the plugins") {
        test("start after the plugins they require, whatever the order of installation") {
            withScope { scope ->
                val described = testService(scope) {
                    install(Needy)
                    install(Base)
                }
                described.plugins shouldBe listOf(BASE, NEEDY)
            }
        }

        test("report a configuration that is invalid under the name of the plugin and leave the plugin out") {
            val refusals = refusalsOf {
                identified()
                install(Greeter) { text = " " }
            }
            refusals shouldBe listOf("plugins[\"greeter\"].text" to Greeting.BLANK)
        }

        test("report a plugin that is installed twice") {
            val refusals = refusalsOf {
                identified()
                install(Base)
                install(Base)
            }
            refusals shouldBe listOf("plugins[\"base\"]" to ViolationCodes.DUPLICATE_PLUGIN)
        }

        test("report a required plugin that is not installed") {
            val refusals = refusalsOf {
                identified()
                install(Needy)
            }
            refusals shouldBe listOf("plugins[\"needy\"]" to ViolationCodes.MISSING_PLUGIN)
        }

        test("report every plugin of a cycle") {
            val refusals = refusalsOf {
                identified()
                install(CycleA)
                install(CycleB)
                install(Selfish)
            }
            refusals shouldContainExactlyInAnyOrder listOf(
                "plugins[\"cycle-a\"]" to ViolationCodes.PLUGIN_CYCLE,
                "plugins[\"cycle-b\"]" to ViolationCodes.PLUGIN_CYCLE,
                "plugins[\"selfish\"]" to ViolationCodes.PLUGIN_CYCLE,
            )
        }

        test("report a setup without a start, with two starts and one that fails") {
            val refusals = refusalsOf {
                identified()
                install(Startless)
                install(Twice)
                install(Throwing)
            }
            refusals shouldContainExactlyInAnyOrder listOf(
                "plugins[\"startless\"]" to ViolationCodes.INVALID_SETUP,
                "plugins[\"twice\"]" to ViolationCodes.INVALID_SETUP,
                "plugins[\"throwing\"]" to ViolationCodes.INVALID_SETUP,
                "plugins[\"throwing\"]" to ViolationCodes.INVALID_SETUP,
            )
        }

        test("refuse to reach a dependency or the contributions while the setup runs") {
            val refusals = refusalsOf {
                identified()
                install(Base)
                install(Eager)
                install(Impatient)
            }
            refusals shouldContainExactlyInAnyOrder listOf(
                "plugins[\"eager\"]" to ViolationCodes.INVALID_SETUP,
                "plugins[\"eager\"]" to ViolationCodes.INVALID_SETUP,
                "plugins[\"impatient\"]" to ViolationCodes.INVALID_SETUP,
                "plugins[\"impatient\"]" to ViolationCodes.INVALID_SETUP,
            )
        }

        test("need a valid name") {
            shouldThrow<IllegalArgumentException> { createPlugin<String>(name = "Bad Name") { start { "" } } }
        }
    }

    context("a description") {
        test("throws every problem at once") {
            withScope { scope ->
                val refusal = shouldThrow<ValidationException> {
                    service(scope = scope, dispatcher = testDispatcher()) { install(Needy) }
                }
                refusal.report.errors.map { violation -> violation.code } shouldContainExactlyInAnyOrder listOf(
                    ViolationCodes.MISSING_IDENTITY,
                )
            }
        }

        test("shows its identity and its plugins") {
            val instance = UuidV7.random()
            val builder = ServiceBuilder(instance)
            builder.identified()
            builder.install(Base)
            val configuration = builder.build()
            configuration.pluginNames shouldBe listOf(BASE)
            configuration.toString() shouldBe "ServiceConfiguration(identity=${configuration.serviceIdentity}, " +
                "plugins=[base])"
            Base.toString() shouldBe "Plugin(base)"
        }
    }
})
