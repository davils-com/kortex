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

import com.davils.kaddon.core.StartFailure
import com.davils.kaddon.testing.testHost
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kortex.core.kontext.fixture.GATEWAY
import com.davils.kortex.core.kontext.fixture.Gateway
import com.davils.kortex.core.kontext.fixture.Gateways
import com.davils.kortex.core.kontext.fixture.LEDGER
import com.davils.kortex.core.kontext.fixture.Ledger
import com.davils.kortex.core.kontext.fixture.Ledgers
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import com.davils.kaddon.core.ViolationCodes as HostCodes

class KontextBindingTest : FunSpec({
    context("a binding to the value of an addon") {
        test("declares what its declaration offers of the instance") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Ledgers)
                    install(Kontext) { bind(Ledgers) { ledger -> val _ = declare(Gateway(ledger.name)) } }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                opened.await<Gateway>().host shouldBe LEDGER
                val _ = host.stop()
            }
        }

        test("refuses a host that does not install the bound addon") {
            withScope { scope ->
                val refusal = shouldThrow<ValidationException> {
                    testHost(scope) { install(Kontext) { bind(Gateways) } }
                }
                refusal.report.errors.map { violation -> violation.code } shouldBe listOf(HostCodes.MISSING_ADDON)
            }
        }
    }

    context("a binding to the id of an addon") {
        test("declares the instance of the addon when it is of the expected class") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Ledgers)
                    install(Kontext) { bind<Ledger>(Ledgers.id) }
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                opened.await<Ledger>() shouldBeSameInstanceAs host.addons.find(Ledgers)
                val _ = host.stop()
            }
        }

        test("fails the start of the addon when the instance is of another class") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Ledgers)
                    install(Kontext) { bind<Gateway>(Ledgers.id) }
                }
                val outcome = host.start()
                val failure = outcome.failureOrNull().shouldBeInstanceOf<StartFailure.AddonFailed>()
                failure.addon shouldBe Kontext.id
                failure.cause shouldBe IllegalStateException::class
                val _ = host.stop()
            }
        }

        test("refuses a host that does not install the addon of the id") {
            withScope { scope ->
                val refusal = shouldThrow<ValidationException> {
                    testHost(scope) { install(Kontext) { bind<Gateway>(Gateways.id) } }
                }
                refusal.report.errors.map { violation -> violation.code } shouldBe listOf(HostCodes.MISSING_ADDON)
            }
        }

        test("orders the start as a binding to the value does") {
            withScope { scope ->
                val host = testHost(scope) {
                    install(Kontext) { bind<Gateway>(Gateways.id) }
                    install(Gateways)
                }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                opened.await<Gateway>().host shouldBe GATEWAY
                val _ = host.stop()
            }
        }
    }
})
