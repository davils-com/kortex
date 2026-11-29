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

package com.davils.kortex.store

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * What one principal, or every principal of one role, may do in the store over the network, as [GrantBuilder]
 * describes it.
 *
 * Immutable and thread-safe.
 *
 * @property principal the id of the principal, such as its SPIFFE id, or null when the grant is for a role.
 * @property role the role, or null when the grant is for a principal.
 * @property reads the ranges it may read and watch; comparisons of a transaction count as reads.
 * @property writes the ranges it may write and delete; any write also lets it grant leases of its own.
 * @property isCompactAllowed whether it may compact the history.
 * @since 1.0.0
 */
public class Grant internal constructor(
    public val principal: String?,
    public val role: String?,
    public val reads: List<KeyRange>,
    public val writes: List<KeyRange>,
    public val isCompactAllowed: Boolean,
) : Validatable {
    override fun ValidationScope.validate() {
        val grantee = principal ?: role.orEmpty()
        if (grantee.isBlank() || grantee.length > MAX_GRANTEE_LENGTH) {
            fail(
                GRANTEE_MESSAGE,
                ViolationCodes.INVALID_GRANTEE,
            )
        }
        val isPermitting = reads.isNotEmpty() || writes.isNotEmpty() || isCompactAllowed
        if (!isPermitting) fail("permits nothing", ViolationCodes.NO_PERMISSION)
    }

    override fun toString(): String =
        "Grant(${principal ?: "role ${role.orEmpty()}"}, reads=${reads.size}, writes=${writes.size}, compact=$isCompactAllowed)"

    private companion object {
        private const val MAX_GRANTEE_LENGTH: Int = 2_048
        private const val GRANTEE_MESSAGE: String = "names a principal or a role of at most 2048 characters"
    }
}
