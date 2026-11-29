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

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.SecureEntropy
import com.davils.kore.testing.TestClock
import com.davils.kortex.core.fixture.testService
import com.davils.kortex.core.fixture.withScope
import com.davils.kortex.core.internal.plugin.ContributionBoard
import com.davils.kortex.core.internal.plugin.Slot
import com.davils.kortex.core.plugin.ContributionKey
import com.davils.kortex.core.plugin.Unconfigured
import com.davils.kortex.core.plugin.createPlugin
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.time.Instant
import kotlin.time.TestTimeSource

private const val ORDERS: String = "orders"
private const val VERSION: String = "1.4.0"
private const val PLUGIN: String = "plugin"
private const val OTHER: String = "other"

private val nobody: ContributionKey<String> = ContributionKey("nobody")

private val Lonely = createPlugin<List<String>>(name = "lonely") {
    val found = collect(nobody)
    start { found.all() }
}

private fun identityOf(name: String): ServiceIdentity = serviceIdentity {
    this.name = name
    version = VERSION
}

class ServiceValuesTest : FunSpec({
    val orders = identityOf(ORDERS)
    val payments = identityOf("payments")

    context("the events") {
        test("are equal by their service and their content") {
            val started = ServiceEvent.Started(orders, listOf(PLUGIN))
            started shouldBe ServiceEvent.Started(orders, listOf(PLUGIN))
            started.hashCode() shouldBe ServiceEvent.Started(orders, listOf(PLUGIN)).hashCode()
            started shouldNotBe ServiceEvent.Started(payments, listOf(PLUGIN))
            started shouldNotBe ServiceEvent.Started(orders, listOf(OTHER))
            started.equals(PLUGIN) shouldBe false
            started.toString() shouldBe "Started(service=$orders, plugins=[plugin])"

            val failed = ServiceEvent.StartFailed(orders, StartFailure.AlreadyStarted)
            failed shouldBe ServiceEvent.StartFailed(orders, StartFailure.AlreadyStarted)
            failed.hashCode() shouldBe ServiceEvent.StartFailed(orders, StartFailure.AlreadyStarted).hashCode()
            failed shouldNotBe ServiceEvent.StartFailed(payments, StartFailure.AlreadyStarted)
            failed shouldNotBe ServiceEvent.StartFailed(orders, StartFailure.ShuttingDown)
            failed.equals(PLUGIN) shouldBe false
            failed.toString() shouldBe "StartFailed(service=$orders, failure=AlreadyStarted)"

            val stopping = ServiceEvent.Stopping(orders)
            stopping shouldBe ServiceEvent.Stopping(orders)
            stopping.hashCode() shouldBe ServiceEvent.Stopping(orders).hashCode()
            stopping shouldNotBe ServiceEvent.Stopping(payments)
            stopping.toString() shouldBe "Stopping(service=$orders)"
        }
    }

    context("the failures of a start") {
        test("are equal by their plugin and their cause") {
            val cause = IllegalStateException(PLUGIN)
            val failed = StartFailure.PluginFailed(PLUGIN, cause)
            failed shouldBe StartFailure.PluginFailed(PLUGIN, cause)
            failed.hashCode() shouldBe StartFailure.PluginFailed(PLUGIN, cause).hashCode()
            failed shouldNotBe StartFailure.PluginFailed(OTHER, cause)
            failed shouldNotBe StartFailure.PluginFailed(PLUGIN, IllegalStateException(OTHER))
            failed.equals(PLUGIN) shouldBe false

            val refused = StartFailure.ShutdownRefused(PLUGIN)
            refused shouldBe StartFailure.ShutdownRefused(PLUGIN)
            refused.hashCode() shouldBe StartFailure.ShutdownRefused(PLUGIN).hashCode()
            refused shouldNotBe StartFailure.ShutdownRefused(OTHER)
            refused.toString() shouldBe "ShutdownRefused(plugin=plugin)"

            StartFailure.AlreadyStarted.toString() shouldBe "AlreadyStarted"
            StartFailure.ShuttingDown.toString() shouldBe "ShuttingDown"
        }
    }

    context("the telemetry") {
        test("is handed to the service as described") {
            withScope { scope ->
                val clock = TestClock(Instant.fromEpochSeconds(0))
                val time = TestTimeSource()
                val registry = meterRegistry()
                val described = testService(scope) {
                    telemetry {
                        meters = registry
                        tracer = Tracer.None
                        this.clock = clock
                        timeSource = time
                    }
                }
                described.meters shouldBeSameInstanceAs registry
                described.stop()
            }
        }

        test("hands its randomness to every plugin") {
            withScope { scope ->
                val fixed = Entropy { 0L }
                val random = createPlugin(name = "random") { start { entropy } }
                val described = testService(scope) {
                    telemetry { entropy = fixed }
                    install(random)
                }
                described.start()
                described.plugin(random) shouldBeSameInstanceAs fixed
                described.stop()
                TelemetryBuilder().entropy shouldBeSameInstanceAs SecureEntropy
            }
        }

        test("shows only whether a bus and a registry were handed in") {
            val builder = TelemetryBuilder()
            builder.events shouldBe null
            builder.meters shouldBe null
            val telemetry = builder.build()
            telemetry.toString() shouldBe "Telemetry(events=false, meters=false)"
            val registered = TelemetryBuilder()
            registered.meters = meterRegistry()
            registered.build().toString() shouldBe "Telemetry(events=false, meters=true)"
        }
    }

    context("a configuration that is not valid") {
        test("has no identity and no plugins") {
            val builder = ServiceBuilder(UuidV7.random())
            builder.shutdown shouldBe null
            builder.validate().isValid shouldBe false
            val configuration = ServiceConfiguration(
                identity = null,
                isIdentityDeclared = false,
                telemetry = TelemetryBuilder().build(),
                shutdown = null,
                installations = emptyList(),
            )
            configuration.pluginNames shouldBe emptyList()
            configuration.toString() shouldBe "ServiceConfiguration(identity=missing, plugins=[])"
            shouldThrow<IllegalStateException> { configuration.serviceIdentity }
        }
    }

    context("the contributions") {
        test("are empty for a key nobody contributes to") {
            withScope { scope ->
                val described = testService(scope) { install(Lonely) }
                described.start()
                described.plugin(Lonely) shouldBe emptyList()
                described.stop()
            }
        }

        test("show their key, and a dependency the plugin it reaches") {
            nobody.toString() shouldBe "ContributionKey(nobody)"
            Unconfigured.toString() shouldBe "Unconfigured"
            val setup = ContributionBoard()
            setup.view(nobody).toString() shouldBe "Contributions(nobody)"
            Slot<String>(PLUGIN).toString() shouldBe "Dependency(plugin)"
        }
    }
})
