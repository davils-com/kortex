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

package com.davils.kortex.addon.authservice.internal.passkey

import kotlinx.io.bytestring.ByteString

private const val PARTY_BYTES: Int = 32
private const val COUNTER_AT: Int = 33
private const val HEAD_BYTES: Int = 37
private const val LENGTH_AT: Int = 53
private const val ID_AT: Int = 55
private const val LONGEST_ID: Int = 1_023
private const val PRESENT: Int = 0x01
private const val VERIFIED: Int = 0x04
private const val ELIGIBLE: Int = 0x08
private const val BACKED_UP: Int = 0x10
private const val ATTESTED: Int = 0x40
private const val EXTENDED: Int = 0x80

internal class AuthenticatorData private constructor(
    val party: ByteString,
    private val flags: Int,
    val counter: Long,
    val credential: AttestedCredential?,
) {
    val isUserPresent: Boolean get() = isSet(PRESENT)

    val isUserVerified: Boolean get() = isSet(VERIFIED)

    val isBackedUp: Boolean get() = isSet(BACKED_UP)

    private val isEligible: Boolean get() = isSet(ELIGIBLE)

    private fun isSet(flag: Int): Boolean = flags and flag != 0

    companion object {
        fun of(bytes: ByteString): AuthenticatorData? {
            if (bytes.size < HEAD_BYTES) return null
            val flags = BigEndian(bytes).byte(PARTY_BYTES)
            val isAttested = flags and ATTESTED != 0
            val isExtended = flags and EXTENDED != 0
            val credential = bytes.takeIf { isAttested }?.let(::credentialOf)
            val end = credential?.let { (_, after) -> after } ?: HEAD_BYTES
            val data = AuthenticatorData(
                party = bytes.substring(startIndex = 0, endIndex = PARTY_BYTES),
                flags = flags,
                counter = BigEndian(bytes).number(start = COUNTER_AT, length = Int.SIZE_BYTES),
                credential = credential?.let { (found, _) -> found },
            )
            val hasMore = bytes.size > end
            val isExact = isAttested == (credential != null) && isExtended == hasMore
            return data.takeIf { isExact && (data.isEligible || !data.isBackedUp) }
        }

        private fun credentialOf(bytes: ByteString): Pair<AttestedCredential, Int>? {
            if (bytes.size <= ID_AT) return null
            val length = BigEndian(bytes).number(start = LENGTH_AT, length = Short.SIZE_BYTES)
            val start = ID_AT + length.toInt()
            val span = CborSpan(bytes).takeIf { length in 1..LONGEST_ID }
            val end = span?.end(start)
            return end?.let { after ->
                val credential = AttestedCredential(
                    id = bytes.substring(startIndex = ID_AT, endIndex = start),
                    publicKey = bytes.substring(startIndex = start, endIndex = after),
                )
                credential to after
            }
        }
    }
}
