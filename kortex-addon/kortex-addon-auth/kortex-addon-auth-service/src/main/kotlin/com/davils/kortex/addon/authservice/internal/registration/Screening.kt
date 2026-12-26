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

import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.authservice.Applicant
import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.RegistrationCheck
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val TIMEOUT: Duration = 5.seconds

internal class Screening(private val checks: List<RegistrationCheck>) {
    suspend fun problems(
        tenant: String,
        identifiers: List<Identifier>,
        values: List<FieldValue>,
    ): Map<String, FieldProblem>? {
        val named = identifiers.associate { identifier -> identifier.kind to identifier.lookup }
        val applicant = Applicant(
            tenant = tenant,
            username = named[IdentifierKind.Username],
            email = named[IdentifierKind.Email],
            phone = named[IdentifierKind.Phone],
            fields = values.associate { value -> value.field.name to value.value },
        )
        return withTimeoutOrNull(TIMEOUT) {
            val answered = attempted { checks.flatMap { check -> check.check(applicant).toList() } }
            answered.getOrNull()?.toMap()
        }
    }
}
