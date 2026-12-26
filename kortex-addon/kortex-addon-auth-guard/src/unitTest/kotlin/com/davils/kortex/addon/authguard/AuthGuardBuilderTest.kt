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

package com.davils.kortex.addon.authguard

import com.davils.kollect.core.health.Impact
import com.davils.kortex.addon.authguard.permission.Attribute
import com.davils.kortex.addon.authguard.permission.AttributeKind
import com.davils.kortex.addon.authguard.permission.PermissionBuilder
import com.davils.kortex.addon.authguard.permission.PermissionCatalogBuilder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.seconds

private const val CLOSE: String = "orders.close"
private const val ORDER: String = "order"
private const val AMOUNT: String = "amount"
private const val LONG: Int = 1_001
private const val MANY: Int = 51

private fun isRefused(configure: PermissionCatalogBuilder.() -> Unit): Boolean {
    val builder = AuthGuardBuilder()
    builder.permissions(configure)
    return builder.validate().errors.isNotEmpty()
}

private fun isRefusedOne(name: String = CLOSE, configure: PermissionBuilder.() -> Unit = {}): Boolean =
    isRefused { permission(name, configure) }

class AuthGuardBuilderTest : FunSpec({
    context("the block of the addon") {
        test("has no permissions unless it is told") {
            val built = AuthGuardBuilder().build()
            built.catalog.permissions shouldBe emptyMap()
            "$built" shouldContain "PermissionCatalog(permissions=[], scopes=[])"
        }

        test("cannot be changed once it is built") {
            val builder = AuthGuardBuilder()
            builder.audience = "orders"
            builder.permissions {
                scope("orders.read")
                permission(CLOSE)
            }
            val permission = PermissionBuilder(CLOSE)
            permission.description = "For good"
            val described = permission.build()
            "$described" shouldBe "PermissionDescription($CLOSE, resource=none, isCritical=false)"
            builder.build().catalog.scopes shouldBe setOf("orders.read")
            listOf<AuthGuardBuilder.() -> Unit>(
                { service = "auth" },
                { audience = null },
                { updateTime = 1.seconds },
                { outageTime = 1.seconds },
                { criticalOutageTime = 1.seconds },
                { proxies = emptyList() },
                { impact = Impact.Degrading },
            ).forEach { change -> shouldThrow<IllegalStateException> { builder.change() } }
            listOf<PermissionBuilder.() -> Unit>(
                { title = "a" },
                { description = null },
                { resource = null },
                { isCritical = true },
                { attribute(AMOUNT, AttributeKind.Number) },
            ).forEach { change -> shouldThrow<IllegalStateException> { permission.change() } }
        }
    }

    context("a permission") {
        test("has a name, a title and words an administrator can use") {
            isRefusedOne { resource = ORDER } shouldBe false
            val closing = PermissionBuilder(CLOSE)
            closing.resource = ORDER
            "${closing.build()}" shouldContain "resource=$ORDER"
            isRefusedOne { description = "Closes it for good" } shouldBe false
            listOf("Orders.close", "orders..close", "", "a".repeat(LONG)).forEach { name ->
                withClue(name) { isRefusedOne(name) { title = "Close" } shouldBe true }
            }
            listOf<PermissionBuilder.() -> Unit>(
                { title = " " },
                { title = "a".repeat(LONG) },
                { description = "a".repeat(LONG) },
                { resource = "two words" },
                { attribute("two words", AttributeKind.Text) },
                { repeat(MANY) { number -> attribute("a$number", AttributeKind.Flag) } },
            ).forEach { configure -> isRefusedOne(configure = configure) shouldBe true }
        }

        test("is declared once, and is no scope as well") {
            val refused = listOf<PermissionCatalogBuilder.() -> Unit>(
                { repeat(2) { permission(CLOSE) } },
                {
                    permission(CLOSE)
                    scope(CLOSE)
                },
                { repeat(LONG) { number -> permission("orders.a$number") } },
            )
            refused.forEach { configure -> isRefused(configure) shouldBe true }
        }

        test("does not show the values of a call") {
            val values = listOf(Attribute.Text("a"), Attribute.Number("1".toBigDecimal()), Attribute.Flag(true))
            values.map { value -> "$value" } shouldBe listOf("Text", "Number", "Flag")
        }
    }
})
