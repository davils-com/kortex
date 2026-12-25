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

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.agent.MeshCredentials
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.MeshHandshake
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.x509.Certificate
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

internal class Acceptance(
    private val crypto: Crypto,
    private val credentials: MeshCredentials,
    private val clock: Clock,
) {
    suspend fun checked(
        issued: Outcome<Enrolled, EnrollmentFailure>,
        isRecovered: Boolean,
    ): Outcome<Fresh, EnrollmentFailure> {
        val enrolled = issued.getOrNull()
        val fresh = enrolled?.let { found -> Fresh(enrolled = found, isRecovered = isRecovered) }
        val isUsable = fresh != null && isTimely(fresh.enrolled.identity.certificate) && isPresentable(fresh)
        return when (issued) {
            is Outcome.Failure -> issued
            is Outcome.Success -> fresh.takeIf { isUsable }.orUnusable()
        }
    }

    private suspend fun isTimely(certificate: Certificate): Boolean {
        val now = clock.now()
        val remaining = credentials.current.identity.certificate.notAfter - now
        val longest = remaining.takeIf(Duration::isPositive) ?: longestWait
        val wait = certificate.notBefore - now
        if (wait <= longest) delay(wait)
        val reached = clock.now()
        return certificate.notBefore <= reached && reached < certificate.notAfter
    }

    private fun isPresentable(fresh: Fresh): Boolean {
        val enrolled = fresh.enrolled
        val inUse = credentials.anchorsWith(fresh)
        val trusted = enrolled.anchors.filter { anchor -> anchor in inUse }
        val isOwn = enrolled.subject == credentials.subject
        return isOwn && trusted.isNotEmpty() && shakes(enrolled, trusted)
    }

    private fun shakes(enrolled: Enrolled, trusted: List<Certificate>): Boolean {
        val bundle = TrustBundle(trustDomain = credentials.trustDomain, x509Authorities = trusted)
        val authorizer = SpiffeAuthorizer.ids(BundleSet(listOf(bundle)), credentials.subject)
        val contexts = MeshContexts(crypto = crypto, identity = enrolled.identity, trusted = trusted)
        val shaken = isolated {
            MeshHandshake.succeeds(client = contexts.client(authorizer), server = contexts.server(authorizer))
        }
        return shaken.getOrDefault(false)
    }

    private fun Fresh?.orUnusable(): Outcome<Fresh, EnrollmentFailure> =
        this?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(EnrollmentFailure.Unusable)

    private companion object {
        private val longestWait: Duration = 1.hours
    }
}
