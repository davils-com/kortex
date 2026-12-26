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
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyConfirmation
import com.davils.kortex.addon.authservice.api.model.AuthTotpConfirmation
import com.davils.kortex.addon.authservice.api.model.AuthTotpRequest
import com.davils.kortex.addon.authservice.api.operation.AuthConfirmPasskeyResponse
import com.davils.kortex.addon.authservice.api.operation.AuthConfirmTotpResponse
import com.davils.kortex.addon.authservice.api.operation.AuthOfferPasskeyResponse
import com.davils.kortex.addon.authservice.api.operation.AuthOfferTotpResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRemovePasskeyResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRemoveTotpResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRenewRecoveryCodesResponse
import com.davils.kortex.addon.authservice.api.server.AuthFactorService
import com.davils.kortex.addon.authservice.internal.enrollment.EnrolledFactor
import com.davils.kortex.addon.authservice.internal.enrollment.Holder
import kotlin.uuid.Uuid

internal class FactorApi : AuthFactorService {
    private val offerTotpRefusals: Refusals<AuthOfferTotpResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthOfferTotpResponse::BadRequest,
            RefusalKind.Refused to AuthOfferTotpResponse::Unauthorized,
            RefusalKind.Forbidden to AuthOfferTotpResponse::Forbidden,
            RefusalKind.Missing to AuthOfferTotpResponse::NotFound,
            RefusalKind.Conflict to AuthOfferTotpResponse::Conflict,
        ),
        unavailable = AuthOfferTotpResponse::ServiceUnavailable,
        throttled = AuthOfferTotpResponse::TooManyRequests,
    )

    private val confirmTotpRefusals: Refusals<AuthConfirmTotpResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthConfirmTotpResponse::BadRequest,
            RefusalKind.Refused to AuthConfirmTotpResponse::Unauthorized,
            RefusalKind.Forbidden to AuthConfirmTotpResponse::Forbidden,
            RefusalKind.Missing to AuthConfirmTotpResponse::NotFound,
            RefusalKind.Conflict to AuthConfirmTotpResponse::Conflict,
        ),
        unavailable = AuthConfirmTotpResponse::ServiceUnavailable,
        throttled = AuthConfirmTotpResponse::TooManyRequests,
    )

    private val removeTotpRefusals: Refusals<AuthRemoveTotpResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthRemoveTotpResponse::Unauthorized,
            RefusalKind.Forbidden to AuthRemoveTotpResponse::Forbidden,
            RefusalKind.Missing to AuthRemoveTotpResponse::NotFound,
            RefusalKind.Conflict to AuthRemoveTotpResponse::Conflict,
        ),
        unavailable = AuthRemoveTotpResponse::ServiceUnavailable,
    )

    private val offerPasskeyRefusals: Refusals<AuthOfferPasskeyResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthOfferPasskeyResponse::Unauthorized,
            RefusalKind.Forbidden to AuthOfferPasskeyResponse::Forbidden,
            RefusalKind.Missing to AuthOfferPasskeyResponse::NotFound,
            RefusalKind.Conflict to AuthOfferPasskeyResponse::Conflict,
        ),
        unavailable = AuthOfferPasskeyResponse::ServiceUnavailable,
        throttled = AuthOfferPasskeyResponse::TooManyRequests,
    )

    private val confirmPasskeyRefusals: Refusals<AuthConfirmPasskeyResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthConfirmPasskeyResponse::BadRequest,
            RefusalKind.Refused to AuthConfirmPasskeyResponse::Unauthorized,
            RefusalKind.Forbidden to AuthConfirmPasskeyResponse::Forbidden,
            RefusalKind.Missing to AuthConfirmPasskeyResponse::NotFound,
            RefusalKind.Conflict to AuthConfirmPasskeyResponse::Conflict,
        ),
        unavailable = AuthConfirmPasskeyResponse::ServiceUnavailable,
        throttled = AuthConfirmPasskeyResponse::TooManyRequests,
    )

    private val removePasskeyRefusals: Refusals<AuthRemovePasskeyResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthRemovePasskeyResponse::Unauthorized,
            RefusalKind.Forbidden to AuthRemovePasskeyResponse::Forbidden,
            RefusalKind.Missing to AuthRemovePasskeyResponse::NotFound,
            RefusalKind.Conflict to AuthRemovePasskeyResponse::Conflict,
        ),
        unavailable = AuthRemovePasskeyResponse::ServiceUnavailable,
    )

    private val renewRecoveryCodesRefusals: Refusals<AuthRenewRecoveryCodesResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthRenewRecoveryCodesResponse::Unauthorized,
            RefusalKind.Forbidden to AuthRenewRecoveryCodesResponse::Forbidden,
            RefusalKind.Missing to AuthRenewRecoveryCodesResponse::NotFound,
            RefusalKind.Conflict to AuthRenewRecoveryCodesResponse::Conflict,
        ),
        unavailable = AuthRenewRecoveryCodesResponse::ServiceUnavailable,
    )

    override suspend fun offerTotp(tenant: String, body: AuthTotpRequest): AuthOfferTotpResponse =
        offerTotpRefusals.answer { visit, desk ->
            val offered = Enrolling(visit, desk).offerTotp(signed(visit), body.label)
            offered.map(AuthOfferTotpResponse::Ok)
        }

    override suspend fun confirmTotp(tenant: String, body: AuthTotpConfirmation): AuthConfirmTotpResponse =
        confirmTotpRefusals.answer { visit, desk ->
            val enrolled = Enrolling(visit, desk).confirmTotp(signed(visit), body.code)
            enrolled.map(AuthConfirmTotpResponse::Ok)
        }

    override suspend fun removeTotp(tenant: String, factor: String): AuthRemoveTotpResponse =
        removeTotpRefusals.answer { visit, desk ->
            val named = Uuid.parseOrNull(factor)?.let { id -> EnrolledFactor.Totp(id) }
            removed(visit = visit, desk = desk, factor = named).map { AuthRemoveTotpResponse.NoContent }
        }

    override suspend fun offerPasskey(tenant: String): AuthOfferPasskeyResponse =
        offerPasskeyRefusals.answer { visit, desk ->
            val offered = Enrolling(visit, desk).offerPasskey(signed(visit))
            offered.map(AuthOfferPasskeyResponse::Ok)
        }

    override suspend fun confirmPasskey(tenant: String, body: AuthPasskeyConfirmation): AuthConfirmPasskeyResponse =
        confirmPasskeyRefusals.answer { visit, desk ->
            val enrolled = Enrolling(visit, desk).confirmPasskey(signed(visit), body)
            enrolled.map(AuthConfirmPasskeyResponse::Ok)
        }

    override suspend fun removePasskey(tenant: String, credential: String): AuthRemovePasskeyResponse =
        removePasskeyRefusals.answer { visit, desk ->
            val named = Wire.bytes(credential)?.let { id -> EnrolledFactor.Key(id) }
            removed(visit = visit, desk = desk, factor = named).map { AuthRemovePasskeyResponse.NoContent }
        }

    override suspend fun renewRecoveryCodes(tenant: String): AuthRenewRecoveryCodesResponse =
        renewRecoveryCodesRefusals.answer { visit, desk ->
            val renewed = Enrolling(visit, desk).renewRecovery(signed(visit))
            renewed.map(AuthRenewRecoveryCodesResponse::Ok)
        }

    private suspend fun removed(visit: Visit, desk: Desk, factor: EnrolledFactor?): Outcome<Unit, Refusal> =
        factor?.let { found -> Enrolling(visit, desk).remove(signed(visit), found) }
            ?: Outcome.Failure(Refusal.unknown)

    private suspend fun signed(visit: Visit): Holder.Signed = Holder.Signed(visit.session())
}
