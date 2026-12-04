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

package com.davils.kortex.core.kontext

import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.Impact
import com.davils.kontext.core.container
import com.davils.kontext.core.container.ContainerState
import com.davils.kontext.core.module
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.kontext.fixture.GATEWAY
import com.davils.kortex.core.kontext.fixture.Gateway
import com.davils.kortex.core.kontext.fixture.Gateways
import com.davils.kortex.core.kontext.fixture.Payments
import com.davils.kortex.core.kontext.fixture.payments
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private val Indicators = createPlugin<List<IndicatorContribution>>(name = "indicators") {
    val contributed = collect(HealthIndicators)
    start { contributed.all() }
}

private fun refusalsOf(configure: KontextBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = KontextBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class KontextTest : FunSpec({
    context("a service with a container") {
        test("holds the instances of its bound plugins and picks the live variant of a module by default") {
            val container = withTestService(configure = {
                install(Gateways)
                install(Kontext) {
                    modules(payments)
                    bind(Gateways)
                }
                install(Indicators)
            }) { tested ->
                val opened = checkNotNull(tested.plugin(Kontext))
                opened.await<Gateway>().host shouldBe GATEWAY
                opened.await<Payments>().charge(amount = 3) shouldBe "$GATEWAY:3"
                val contribution = checkNotNull(tested.plugin(Indicators)).single()
                contribution.name shouldBe KontextBuilder.DEFAULT_INDICATOR
                contribution.impact shouldBe Impact.Critical
                contribution.indicator.check().status shouldBe HealthStatus.Up
                opened.state.value shouldBe ContainerState.Running
                opened
            }
            container.state.value shouldBe ContainerState.Closed
        }

        test("switches a downstream service to its mock with the profile of the container") {
            val charged = withTestService(configure = {
                install(Kontext) {
                    profile = Profiles.MOCK
                    indicator = "payments_container"
                    impact = Impact.Degrading
                    modules(payments)
                }
            }) { tested ->
                val opened = checkNotNull(tested.plugin(Kontext))
                opened.await<Payments>().charge(amount = 5)
            }
            charged shouldBe "mock:5"
        }
    }

    context("the close of a container") {
        test("fails when an instance of the container fails to close") {
            val broken = module("test.broken") {
                single(eager = true, close = { _: Gateway -> error("broken") }) { Gateway(GATEWAY) }
            }
            val opened = container(Profiles.LIVE) { modules(broken) }
            shouldThrow<IllegalStateException> { closed(opened) }.message shouldBe
                "1 instances of the container failed to close"
        }
    }

    context("the description") {
        test("refuses an indicator kollect does not accept and a plugin bound twice") {
            refusalsOf {
                indicator = "Bad-Name"
                bind(Gateways)
                bind(Gateways)
            } shouldContainExactlyInAnyOrder listOf(
                "indicator" to ViolationCodes.INVALID_INDICATOR,
                "bindings" to ViolationCodes.DUPLICATE_BINDING,
            )
            val builder = KontextBuilder()
            builder.modules(payments)
            builder.bind(Gateways)
            val configuration = builder.build()
            configuration.profile shouldBe Profiles.LIVE
            configuration.modules.size shouldBe 1
            configuration.toString() shouldContain "profile=live, modules=1, bindings=[Binding(gateways)]"
        }
    }
})
