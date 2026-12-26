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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.StateLimits
import com.davils.kortex.controlplane.authority.internal.state.wholeNow
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.core.audit.AuditAction
import com.davils.krypt.core.telemetry.AuditTrail
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.X509Limits
import com.davils.krypt.x509.crl.RevocationLists
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

private const val ENTRIES: String = "entries"

private val publish: AuditAction = AuditAction("authority.publish-crl")

internal class ListIssuance(
    private val authority: CertificateAuthority,
    private val store: EtcdRepository,
    private val validity: Duration,
    maxBytes: Int = StateLimits.MAX_LIST_BYTES,
) {
    private val crypto = authority.crypto
    private val certificates = Certificates(crypto)
    private val lists = RevocationLists(crypto = crypto, limits = X509Limits(maximumBytes = maxBytes))
    private val trail = AuditTrail(crypto.environment)

    suspend fun issue(): IssuedList {
        val now = crypto.wholeNow()
        val kept = store.kept()
        val authorityId = authorityKeyId()
        val next = DerInteger.of(store.nextCrlNumber())
        val list = lists.issue(authority.signer) {
            issuer = authority.certificate.subject
            thisUpdate = now
            nextUpdate = now + validity
            number = next
            kept.entries.forEach { entry ->
                revoke(
                    serialNumber = entry.revocation.serialNumber,
                    revokedAt = entry.revocation.revokedAt,
                    reason = entry.revocation.reason,
                    invalidAt = entry.revocation.invalidAt,
                )
            }
            extensions { authorityKeyIdentifier(authorityId) }
        }
        val attributes = mapOf(ENTRIES to kept.entries.size.toString())
        trail.require(action = publish, subject = next.toString(), attributes = attributes)
        val expired = kept.entries.filter { entry -> entry.notAfter?.let { end -> end < now } == true }
        return IssuedList(
            list = list,
            expiresAt = now + validity,
            expired = expired.map { entry -> entry.revocation.serialNumber },
            unreadable = kept.unreadable,
        )
    }

    private suspend fun authorityKeyId(): ByteString = authority.certificate.extensions.subjectKeyIdentifier
        ?: certificates.keyIdentifier(authority.signer.publicKey)
}
