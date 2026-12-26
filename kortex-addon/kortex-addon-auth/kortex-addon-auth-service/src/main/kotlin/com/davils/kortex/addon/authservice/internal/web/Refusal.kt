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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.api.model.AuthError
import com.davils.kortex.addon.authservice.api.model.AuthErrorCode
import kotlin.time.Instant

internal class Refusal(
    val kind: RefusalKind,
    val code: AuthErrorCode,
    val until: Instant? = null,
    private val fields: Map<String, FieldProblem> = emptyMap(),
    private val password: Set<PasswordProblem> = emptySet(),
) {
    val error: AuthError
        get() {
            val told = fields.mapValues { (_, problem) -> Wire.fieldProblem(problem) }
            val weak = password.map(Wire::passwordProblem)
            return AuthError(
                code = code,
                fields = told.takeIf { found -> found.isNotEmpty() },
                password = weak.takeIf { found -> found.isNotEmpty() },
            )
        }

    override fun toString(): String = "Refusal($kind, $code)"

    companion object {
        val malformed: Refusal = Refusal(RefusalKind.Invalid, AuthErrorCode.INVALID)
        val refused: Refusal = Refusal(RefusalKind.Refused, AuthErrorCode.REFUSED)
        val foreign: Refusal = Refusal(RefusalKind.Forbidden, AuthErrorCode.FOREIGN_ORIGIN)
        val notAllowed: Refusal = Refusal(RefusalKind.Forbidden, AuthErrorCode.NOT_ALLOWED)
        val notActive: Refusal = Refusal(RefusalKind.Forbidden, AuthErrorCode.NOT_ACTIVE)
        val proofNeeded: Refusal = Refusal(RefusalKind.Forbidden, AuthErrorCode.PROOF_NEEDED)
        val unknown: Refusal = Refusal(RefusalKind.Missing, AuthErrorCode.UNKNOWN)
        val lastFactor: Refusal = Refusal(RefusalKind.Conflict, AuthErrorCode.LAST_FACTOR)
        val tooMany: Refusal = Refusal(RefusalKind.Conflict, AuthErrorCode.TOO_MANY_FACTORS)
        val lastOwner: Refusal = Refusal(RefusalKind.Conflict, AuthErrorCode.LAST_OWNER)
        val unavailable: Refusal = Refusal(RefusalKind.Unavailable, AuthErrorCode.UNAVAILABLE)

        fun throttled(until: Instant): Refusal =
            Refusal(kind = RefusalKind.Throttled, code = AuthErrorCode.THROTTLED, until = until)

        fun invalid(password: Set<PasswordProblem>, fields: Map<String, FieldProblem> = emptyMap()): Refusal = Refusal(
            kind = RefusalKind.Invalid,
            code = AuthErrorCode.INVALID,
            fields = fields,
            password = password,
        )
    }
}
