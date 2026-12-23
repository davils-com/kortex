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

@file:OptIn(ExperimentalSerializationApi::class)

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.x509.RevocationReason
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlin.time.Instant

private val cbor: Cbor = Cbor { ignoreUnknownKeys = true }

private val reasons: Map<Int, RevocationReason> = RevocationReason.entries.associateBy(RevocationReason::code)

internal fun encoded(revocation: Revocation): ByteString {
    val wire = WireRevocation(
        serial = revocation.serialNumber.bytes.toByteArray(),
        revokedAt = revocation.revokedAt.epochSeconds,
        reason = revocation.reason?.code ?: WireRevocation.NO_REASON,
        invalidAt = revocation.invalidAt?.epochSeconds,
    )
    return ByteString(cbor.encodeToByteArray(wire))
}

internal fun revocationOf(bytes: ByteString): Revocation {
    val wire = cbor.decodeFromByteArray<WireRevocation>(bytes.toByteArray())
    val serial = checkNotNull(DerInteger.decodeOrNull(ByteString(wire.serial))) { "A revocation names its certificate" }
    return Revocation(
        serialNumber = serial,
        revokedAt = Instant.fromEpochSeconds(wire.revokedAt),
        reason = reasons[wire.reason],
        invalidAt = wire.invalidAt?.let(Instant::fromEpochSeconds),
    )
}

internal fun encoded(token: WireToken): ByteString = ByteString(cbor.encodeToByteArray(token))

internal fun tokenOf(bytes: ByteString): WireToken = cbor.decodeFromByteArray<WireToken>(bytes.toByteArray())

internal fun encoded(number: Long): ByteString = ByteString(cbor.encodeToByteArray(number))

internal fun numberOf(bytes: ByteString): Long = cbor.decodeFromByteArray<Long>(bytes.toByteArray())
