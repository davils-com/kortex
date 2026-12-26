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

package com.davils.kortex.addon.authservice.internal.enrollment

import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.krypt.core.SecretText
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal sealed interface EnrollmentResult {
    class TotpOffered(
        val id: Uuid,
        val name: String,
        val secret: SecretText,
        val digest: TotpDigest,
    ) : EnrollmentResult {
        override fun toString(): String = "TotpOffered($id)"
    }

    class PasskeyOffered(
        val token: SecretText,
        val user: ByteString,
        val name: String,
        val request: PasskeyRequest,
        val expiresAt: Instant,
    ) : EnrollmentResult {
        override fun toString(): String = "PasskeyOffered(until=$expiresAt)"
    }

    class Enrolled(val recoveryCodes: List<String>, val signedIn: LoginResult.SignedIn?) : EnrollmentResult {
        override fun toString(): String = "Enrolled(${recoveryCodes.size} recovery codes)"
    }

    class Throttled(val until: Instant) : EnrollmentResult {
        override fun toString(): String = "Throttled(until=$until)"
    }

    data object Removed : EnrollmentResult

    data object StepUpNeeded : EnrollmentResult

    data object LastFactor : EnrollmentResult

    data object TooMany : EnrollmentResult

    data object Refused : EnrollmentResult
}
