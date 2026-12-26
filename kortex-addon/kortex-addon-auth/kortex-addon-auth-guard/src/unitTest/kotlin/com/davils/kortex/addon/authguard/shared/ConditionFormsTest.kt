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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authguard.shared

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val TEXT: String = "text"
private const val NUMBER: String = "number"
private const val FLAG: String = "flag"
private const val TIME: String = "time"
private const val NETWORK: String = "network"
private const val ASSURANCE: String = "assurance"
private const val OWNER: String = "owner"
private const val AMOUNT: String = "amount"
private const val ZONE: String = "Europe/Berlin"
private const val BRANCH: String = "branch"
private const val PLACE: String = "north"
private const val URGENT: String = "isUrgent"
private const val HOME: String = "10.0.0.0/8"
private const val STRONG: String = "Multiple"
private const val SET: String = "true"
private const val MONDAY: String = "monday"
private const val MORNING: String = "08:00"

class ConditionFormsTest : FunSpec({
    context("a condition") {
        test("is one the agents can read") {
            listOf(
                AgentsCondition(kind = TEXT, name = BRANCH, values = listOf(PLACE)),
                AgentsCondition(kind = NUMBER, name = AMOUNT, most = "100.50"),
                AgentsCondition(kind = NUMBER, name = AMOUNT, values = listOf("1", "2")),
                AgentsCondition(kind = FLAG, name = URGENT, values = listOf(SET)),
                AgentsCondition(kind = OWNER),
                AgentsCondition(kind = TIME, name = ZONE, least = MORNING, most = "18:00"),
                AgentsCondition(kind = TIME, name = ZONE, values = listOf(MONDAY)),
                AgentsCondition(kind = NETWORK, values = listOf(HOME, "2001:db8::/32")),
                AgentsCondition(kind = ASSURANCE, least = STRONG, most = "600"),
            ).forEach { condition -> withClue(condition.kind) { ConditionForms.isReadable(condition) shouldBe true } }
        }

        test("is refused when a part is missing, too much or cannot be read") {
            listOf(
                AgentsCondition(kind = "script", name = "eval"),
                AgentsCondition(kind = TEXT, values = listOf(PLACE)),
                AgentsCondition(kind = TEXT, name = " ", values = listOf(PLACE)),
                AgentsCondition(kind = TEXT, name = BRANCH),
                AgentsCondition(kind = TEXT, name = BRANCH, values = emptyList()),
                AgentsCondition(kind = TEXT, name = BRANCH, values = listOf(PLACE), most = "a"),
                AgentsCondition(kind = TEXT, name = BRANCH, values = listOf(PLACE), least = "a"),
                AgentsCondition(kind = NUMBER, name = AMOUNT),
                AgentsCondition(kind = NUMBER, name = AMOUNT, most = "much"),
                AgentsCondition(kind = NUMBER, most = "1"),
                AgentsCondition(kind = FLAG, name = URGENT, values = listOf("yes")),
                AgentsCondition(kind = FLAG, name = URGENT),
                AgentsCondition(kind = FLAG, values = listOf(SET)),
                AgentsCondition(kind = FLAG, name = URGENT, values = listOf(SET), most = "1"),
                AgentsCondition(kind = OWNER, name = AMOUNT),
                AgentsCondition(kind = OWNER, values = listOf("me")),
                AgentsCondition(kind = TIME, least = MORNING),
                AgentsCondition(kind = TIME, name = "Mars/Base", least = MORNING),
                AgentsCondition(kind = TIME, name = ZONE),
                AgentsCondition(kind = TIME, name = ZONE, values = emptyList()),
                AgentsCondition(kind = TIME, name = ZONE, values = listOf("someday")),
                AgentsCondition(kind = TIME, name = ZONE, most = "26:00"),
                AgentsCondition(kind = NETWORK, values = listOf("10.0.0.0/99")),
                AgentsCondition(kind = NETWORK),
                AgentsCondition(kind = NETWORK, values = listOf(HOME), least = "1"),
                AgentsCondition(kind = NETWORK, name = "home", values = listOf(HOME)),
                AgentsCondition(kind = ASSURANCE),
                AgentsCondition(kind = ASSURANCE, least = STRONG, values = listOf(PLACE)),
                AgentsCondition(kind = OWNER, most = "1"),
                AgentsCondition(kind = ASSURANCE, least = "Strong"),
                AgentsCondition(kind = ASSURANCE, most = "0"),
                AgentsCondition(kind = ASSURANCE, most = "soon"),
                AgentsCondition(kind = ASSURANCE, least = STRONG, name = "level"),
            ).forEach { condition -> withClue(condition.kind) { ConditionForms.isReadable(condition) shouldBe false } }
        }
    }
})
