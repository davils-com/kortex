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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.authority.isCellAuthority
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.path.PathValidation
import com.davils.krypt.x509.path.PathValidator
import com.davils.krypt.x509.path.TrustAnchor
import com.davils.krypt.x509.path.ValidationParameters

@OptIn(DavilsInternal::class)
internal class BundleCheck(val crypto: Crypto, roots: List<Certificate>, private val own: TrustDomain) {
    private val certificates: Certificates = Certificates(crypto)
    private val validator: PathValidator = PathValidator(crypto = crypto, anchors = roots.map(TrustAnchor::of))
    val isFederated: Boolean = roots.isNotEmpty()

    suspend fun isAccepted(bundle: ControlPlaneTrustBundle, stored: ControlPlaneTrustBundle?): Boolean {
        val isNewer = stored == null || bundle.sequence > stored.sequence
        val isUnmoved = stored == null || bundle.trustDomain == stored.trustDomain
        return isNewer && isUnmoved && refusalOf(bundle) == null
    }

    suspend fun refusalOf(bundle: ControlPlaneTrustBundle): TrustBundleRefusal? {
        val authorities = authoritiesOf(bundle).orEmpty()
        val isForeign = bundle.trustDomain != own.name
        val areConstrained = authorities.all { authority -> isCellAuthority(authority, bundle.trustDomain) }
        return TrustBundleRefusal.MissingRoots.takeUnless { isFederated }
            ?: TrustBundleRefusal.Unreadable.takeUnless { areUsable(authorities) }
            ?: TrustBundleRefusal.TrustDomain.takeUnless { isForeign && areConstrained }
            ?: TrustBundleRefusal.Chain.takeUnless { authorities.all { authority -> isRooted(authority) } }
    }

    fun authoritiesOf(bundle: ControlPlaneTrustBundle): List<Certificate>? {
        if (bundle.certificates.size > MAX_CERTIFICATES) return null
        val decoded = bundle.certificates.map { text ->
            val read = certificates.decodePem(text).getOrNull()
            read?.singleOrNull()
        }
        return decoded.filterNotNull().takeIf { found -> found.size == decoded.size && found.isNotEmpty() }
    }

    private fun areUsable(authorities: List<Certificate>): Boolean =
        authorities.isNotEmpty() && isolated { authorities.map(TrustAnchor::of) }.isSuccess

    private suspend fun isRooted(authority: Certificate): Boolean {
        val parameters = ValidationParameters(isRevocationRequired = false)
        return validator.validate(leaf = authority, parameters = parameters) is PathValidation.Valid
    }

    private companion object {
        private const val MAX_CERTIFICATES: Int = 8
    }
}
