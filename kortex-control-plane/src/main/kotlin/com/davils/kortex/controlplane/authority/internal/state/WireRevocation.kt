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

package com.davils.kortex.controlplane.authority.internal.state

import kotlinx.serialization.Serializable

@Serializable
internal class WireRevocation(
    val serial: ByteArray,
    val revokedAt: Long,
    val reason: Int = NO_REASON,
    val invalidAt: Long? = null,
    val notAfter: Long? = null,
) {
    companion object {
        const val NO_REASON: Int = -1
    }
}
