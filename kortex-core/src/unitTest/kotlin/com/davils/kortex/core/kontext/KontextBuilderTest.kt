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

import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.kontext.fixture.Gateways
import com.davils.kortex.core.kontext.fixture.payments
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun refusalsOf(configure: KontextBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = KontextBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class KontextBuilderTest : FunSpec({
    context("the description of the container") {
        test("refuses an addon bound twice, by its value or by its id") {
            refusalsOf {
                bind(Gateways)
                bind(Gateways)
            } shouldBe listOf("bindings" to ViolationCodes.DUPLICATE_BINDING)
            refusalsOf {
                bind(Gateways)
                bind<Any>(Gateways.id)
            } shouldBe listOf("bindings" to ViolationCodes.DUPLICATE_BINDING)
        }

        test("keeps the profile and the modules and closes once it was built") {
            val builder = KontextBuilder()
            builder.modules(payments)
            builder.bind(Gateways)
            val configuration = builder.build()
            configuration.profile shouldBe Profiles.LIVE
            configuration.modules shouldBe listOf(payments)
            shouldThrow<IllegalStateException> { builder.profile = Profiles.MOCK }
        }
    }

    context("the text of the addon and its configuration") {
        test("shows the id, the profile, counts and the ids of the bound addons, never a module or a declaration") {
            val builder = KontextBuilder()
            builder.modules(payments)
            builder.bind(Gateways) { _ -> }
            Kontext.toString() shouldBe "Addon(com.davils.kortex.kontext)"
            builder.build().toString() shouldBe
                "KontextConfiguration(profile=live, modules=1, bindings=[Binding(com.acme.gateways)])"
        }
    }
})
