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

package com.davils.kortex.controlplane.internal.coordination

import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal class Scope(val service: String, val lease: String) {
    private val root: String = "$ROOT$service/"

    val serviceRecords: ByteString = (root + "records/").encodeToByteString()

    val serviceClaims: ByteString = (root + "claims/").encodeToByteString()

    val leaseKey: ByteString = (root + "leases/" + lease).encodeToByteString()

    fun claimKey(key: String): ByteString = (root + "claims/" + lease + "/" + key).encodeToByteString()

    fun recordKey(key: String): ByteString = (root + "records/" + lease + "/" + key).encodeToByteString()

    private companion object {
        private const val ROOT: String = "/kortex/coordination/"
    }
}
