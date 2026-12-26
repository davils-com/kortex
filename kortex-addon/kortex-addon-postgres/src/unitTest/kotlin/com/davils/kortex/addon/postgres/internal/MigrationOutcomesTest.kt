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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.migration.Drift
import com.davils.kostgres.migration.DriftKind
import com.davils.kostgres.migration.MigrationFailure
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith

private fun refusalOf(failure: MigrationFailure): String {
    val refused = shouldThrow<StartRefusedException> { Outcome.Failure(failure).orRefuse("outbox") }
    return refused.message.orEmpty()
}

class MigrationOutcomesTest : FunSpec({
    context("the outcome of a migration") {
        test("is its value, or refuses the start with the reason") {
            Outcome.Success(1).orRefuse("outbox") shouldBe 1
            refusalOf(MigrationFailure.Source("no scripts")) shouldBe "The migration of the outbox failed: no scripts"
            refusalOf(MigrationFailure.Engine("locked")) shouldEndWith ": locked"
            refusalOf(MigrationFailure.Database(DatabaseFailure.Closed)) shouldEndWith DatabaseFailure.Closed.message
            val drift = Drift(version = "1", description = "create payment", kind = DriftKind.Checksum)
            refusalOf(MigrationFailure.Drifted(listOf(drift))) shouldEndWith "$drift"
        }
    }
})
