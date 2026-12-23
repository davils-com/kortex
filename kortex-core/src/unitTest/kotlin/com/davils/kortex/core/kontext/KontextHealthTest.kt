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

import com.davils.kaddon.core.health.HealthStatus
import com.davils.kaddon.testing.testHost
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.kontext.fixture.withScope
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class KontextHealthTest : FunSpec({
    context("the health of Kontext") {
        test("is up while the container runs and down once it closed") {
            withScope { scope ->
                val host = testHost(scope) { install(Kontext) { } }
                host.start().failureOrNull() shouldBe null
                val opened = checkNotNull(host.addons.find(Kontext))
                val running = host.health().addons.single { health -> health.addon == Kontext.id }
                running.status shouldBe HealthStatus.Up
                val _ = opened.close()
                val closed = host.health().addons.single { health -> health.addon == Kontext.id }
                closed.status shouldBe HealthStatus.Down
                val _ = host.stop()
            }
        }
    }
})
