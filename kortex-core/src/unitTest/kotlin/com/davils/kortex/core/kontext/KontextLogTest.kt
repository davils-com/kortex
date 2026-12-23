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

import com.davils.kaddon.testing.LoggedRecord
import com.davils.kaddon.testing.RecordingLogger
import com.davils.kaddon.testing.testHost
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.kontext.fixture.Gateways
import com.davils.kortex.core.kontext.fixture.Ledger
import com.davils.kortex.core.kontext.fixture.broken
import com.davils.kortex.core.kontext.fixture.payments
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain

private const val SECRET: String = "s3cr3t"

private fun RecordingLogger.single(message: String): LoggedRecord =
    records.single { record -> record.message == message }

private fun LoggedRecord.text(field: String): String = "${fields.getValue(field)}".removeSurrounding("\"")

class KontextLogTest : FunSpec({
    context("the log of the container") {
        test("shows its profile and how much it holds") {
            withScope { scope ->
                val logger = RecordingLogger()
                val host = testHost(scope) {
                    this.logger = logger
                    install(Gateways)
                    install(Kontext) {
                        modules(payments)
                        bind(Gateways)
                    }
                }
                host.start().failureOrNull() shouldBe null
                val opened = logger.single("The container was opened and holds the instances of its addons")
                opened.text("profile") shouldBe "live"
                opened.text("modules") shouldBe "1"
                opened.text("bindings") shouldBe "1"
                val _ = host.stop()
            }
        }

        test("names the addon whose instance could not be declared, without the message of the failure") {
            withScope { scope ->
                val logger = RecordingLogger()
                val host = testHost(scope) {
                    this.logger = logger
                    install(Gateways)
                    install(Kontext) { bind(Gateways) { _ -> error(SECRET) } }
                }
                host.start().failureOrNull() shouldNotBe null
                val failed = logger.single("The instance of an addon could not be declared in the container")
                failed.text("bound") shouldBe Gateways.id.value
                failed.text("cause") shouldBe "IllegalStateException"
                logger.records.joinToString { record -> record.message + record.fields } shouldNotContain SECRET
                val _ = host.stop()
            }
        }

        test("names no cause when the class of the failure has no name") {
            withScope { scope ->
                val logger = RecordingLogger()
                val nameless = object : RuntimeException(SECRET) {}
                val host = testHost(scope) {
                    this.logger = logger
                    install(Gateways)
                    install(Kontext) { bind(Gateways) { _ -> throw nameless } }
                }
                host.start().failureOrNull() shouldNotBe null
                val failed = logger.single("The instance of an addon could not be declared in the container")
                failed.text("cause") shouldBe ""
                val _ = host.stop()
            }
        }

        test("counts the instances that failed to close") {
            withScope { scope ->
                val logger = RecordingLogger()
                val host = testHost(scope) {
                    this.logger = logger
                    install(Kontext) { modules(broken) }
                }
                host.start().failureOrNull() shouldBe null
                checkNotNull(host.addons.find(Kontext)).await<Ledger>().name shouldBe "broken"
                val _ = host.stop()
                logger.single("Instances of the container failed to close").text("instances") shouldBe "1"
            }
        }
    }
})
