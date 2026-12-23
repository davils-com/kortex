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

@file:OptIn(ExperimentalStdlibApi::class)

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.krypt.asn1.DerInteger
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val ROOT: String = "/kortex/authority/"
private const val REVOKED: String = ROOT + "revoked/"

internal object Paths {
    const val LEADER: String = ROOT + "leader"

    val revocations: ByteString = REVOKED.encodeToByteString()

    val crlNumber: ByteString = (ROOT + "crl/number").encodeToByteString()

    val crl: ByteString = (ROOT + "crl/current").encodeToByteString()

    fun certificate(serial: DerInteger): ByteString = keyOf(ROOT + "certificates/", serial)

    fun revocation(serial: DerInteger): ByteString = keyOf(REVOKED, serial)

    fun token(id: String): ByteString = (ROOT + "tokens/" + id).encodeToByteString()

    private fun keyOf(prefix: String, serial: DerInteger): ByteString =
        (prefix + serial.bytes.toByteArray().toHexString()).encodeToByteString()
}
