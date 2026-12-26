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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.model.AuthEnrollmentAnswer
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyConfirmation
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyOffer
import com.davils.kortex.addon.authservice.api.model.AuthTotpOffer
import com.davils.kortex.addon.authservice.internal.enrollment.CreatedPasskey
import com.davils.kortex.addon.authservice.internal.enrollment.EnrolledFactor
import com.davils.kortex.addon.authservice.internal.enrollment.EnrollmentResult
import com.davils.kortex.addon.authservice.internal.enrollment.Holder
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.krypt.core.SecretText
import kotlin.uuid.Uuid

internal class Enrolling(private val visit: Visit, private val desk: Desk) {
    private val tenant: Uuid = desk.tenant.id
    private val answers: EnrollmentAnswers = EnrollmentAnswers(visit, desk)

    suspend fun offerTotp(holder: Holder, label: String): Outcome<AuthTotpOffer, Refusal> {
        val begun = desk.enrollments.beginTotp(tenant = tenant, holder = holder, label = label, origin = visit.origin)
        return begun.reported { result -> answers.totp(result) }
    }

    suspend fun confirmTotp(holder: Holder, code: String): Outcome<AuthEnrollmentAnswer, Refusal> {
        val confirmed = desk.enrollments.confirmTotp(
            tenant = tenant,
            holder = holder,
            code = code,
            origin = visit.origin,
        )
        return confirmed.reported { result -> answers.enrolled(result) }
    }

    suspend fun offerPasskey(holder: Holder): Outcome<AuthPasskeyOffer, Refusal> {
        val begun = desk.enrollments.beginPasskey(tenant = tenant, holder = holder, origin = visit.origin)
        return begun.reported { result -> answers.passkey(result) }
    }

    suspend fun confirmPasskey(holder: Holder, sent: AuthPasskeyConfirmation): Outcome<AuthEnrollmentAnswer, Refusal> {
        val creation = PasskeyForms.creationOf(sent.passkey) ?: return Outcome.Failure(Refusal.malformed)
        val created = CreatedPasskey(token = SecretText.of(sent.offer), creation = creation, label = sent.label)
        val confirmed = desk.enrollments.confirmPasskey(
            tenant = tenant,
            holder = holder,
            created = created,
            origin = visit.origin,
        )
        return confirmed.reported { result -> answers.enrolled(result) }
    }

    suspend fun remove(holder: Holder.Signed, factor: EnrolledFactor): Outcome<Unit, Refusal> {
        val removed = desk.enrollments.remove(tenant = tenant, holder = holder, factor = factor, origin = visit.origin)
        return removed.reported { result -> answers.removed(result) }
    }

    suspend fun renewRecovery(holder: Holder.Signed): Outcome<AuthEnrollmentAnswer, Refusal> {
        val renewed = desk.enrollments.renewRecovery(tenant = tenant, holder = holder, origin = visit.origin)
        return renewed.reported { result -> answers.enrolled(result) }
    }

    private inline fun <T> Outcome<EnrollmentResult, DatabaseFailure>.reported(
        block: (EnrollmentResult) -> Outcome<T, Refusal>,
    ): Outcome<T, Refusal> = mapFailure { Refusal.unavailable }.flatMap(block)
}
