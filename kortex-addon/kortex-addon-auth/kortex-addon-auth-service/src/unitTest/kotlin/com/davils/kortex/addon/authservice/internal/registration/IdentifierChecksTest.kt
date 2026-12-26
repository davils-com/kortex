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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val EMPTY: String = " "
private const val NAME: String = "miriam"
private const val BROKEN: String = "a b"

private fun problemOf(presence: Presence, text: String?): FieldProblem? {
    val checks = IdentifierChecks(mapOf(IdentifierKind.Username to presence))
    val submitted = listOfNotNull(text).associateBy { IdentifierKind.Username }
    return checks.problems(submitted)["username"]
}

class IdentifierChecksTest : FunSpec({
    context("a user name") {
        test("is demanded, taken or refused as the tenant asks for it") {
            val told = mapOf(
                Presence.Required to listOf(FieldProblem.Missing, FieldProblem.Missing, null, FieldProblem.Malformed),
                Presence.Optional to listOf(null, null, null, FieldProblem.Malformed),
                Presence.Off to listOf(null, null, FieldProblem.Unknown, FieldProblem.Unknown),
            )
            told.forEach { (presence, problems) ->
                val found = listOf(null, EMPTY, NAME, BROKEN).map { text -> problemOf(presence, text) }
                withClue(presence) { found shouldBe problems }
            }
        }
    }
})
