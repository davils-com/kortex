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

package com.davils.kortex.controlplane.authority.internal.api

import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.model.AuthorityErrorCode
import com.davils.kortex.network.api.authority.model.AuthorityIssued
import com.davils.krypt.x509.Certificate

private val codes: Map<AuthorityFailure, AuthorityErrorCode> = mapOf(
    AuthorityFailure.InvalidRequest to AuthorityErrorCode.INVALID_REQUEST,
    AuthorityFailure.InvalidTtl to AuthorityErrorCode.INVALID_REQUEST,
    AuthorityFailure.InvalidToken to AuthorityErrorCode.INVALID_TOKEN,
    AuthorityFailure.Denied to AuthorityErrorCode.DENIED,
    AuthorityFailure.NotRevocable to AuthorityErrorCode.DENIED,
    AuthorityFailure.Unavailable to AuthorityErrorCode.UNAVAILABLE,
)

internal fun errorOf(failure: AuthorityFailure): AuthorityError = AuthorityError(code = codes.getValue(failure))

internal fun issuedOf(certificates: List<Certificate>, issuing: IssuingAuthority): AuthorityIssued = AuthorityIssued(
    certificates = certificates.map(::textOf),
    authorities = issuing.anchors.map(::textOf),
    sequence = issuing.bundleSequence,
)
