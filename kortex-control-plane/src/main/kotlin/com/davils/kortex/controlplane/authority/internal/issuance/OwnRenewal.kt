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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.controlplane.authority.OwnCredentials
import com.davils.kortex.controlplane.authority.internal.ActionLimits
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.Renewal
import com.davils.kortex.network.enrollment.renewal.Validity
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.keystore.Identity
import kotlinx.coroutines.withTimeoutOrNull

internal fun AddonContext.ownRenewal(credentials: OwnCredentials, authority: CertificateAuthority): Renewal<Identity> {
    val validity = { Validity(credentials.certificate) }
    return Renewal(
        renewing = {
            val issued = withTimeoutOrNull(ActionLimits.ISSUE) { credentials.issuance.issue(authority) }
            issued?.mapFailure { EnrollmentFailure.Unavailable } ?: Outcome.Failure(EnrollmentFailure.Unavailable)
        },
        validity = validity,
        rotate = credentials::rotate,
        clock = clock,
        entropy = entropy,
        report = OwnReports(events = events, meters = meters, validity = validity, clock = clock),
    )
}
