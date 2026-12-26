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

package com.davils.kortex.addon.postgres.internal

import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.SqlState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class CoordinationFailuresTest : FunSpec({
    context("a failure of the database") {
        test("becomes the failure of the coordination that tells what is known") {
            val cases = mapOf(
                DatabaseFailure.Closed to CoordinationFailure.Unavailable,
                DatabaseFailure.Rejected(RejectionKind.CircuitOpen) to CoordinationFailure.Unavailable,
                DatabaseFailure.Connection(Phase.Commit) to CoordinationFailure.Indeterminate,
                DatabaseFailure.Server(SqlState("42501")) to CoordinationFailure.Denied,
                DatabaseFailure.Server(SqlState("40001")) to CoordinationFailure.Unavailable,
            )
            cases.forEach { (failure, expected) -> coordinationFailureOf(failure) shouldBe expected }
        }
    }
})
