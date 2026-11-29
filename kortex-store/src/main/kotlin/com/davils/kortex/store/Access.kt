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

import com.davils.kore.core.principal.Principal
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * Who may do what in the store over the network, as [AccessBuilder] describes it. A principal that no grant names
 * may do nothing; the service itself always may do everything.
 *
 * Immutable and thread-safe.
 *
 * @property grants the grants.
 * @since 1.0.0
 */
public class Access internal constructor(public val grants: List<Grant>) : Validatable {
    override fun ValidationScope.validate() {
        if (grants.size <= MAX_GRANTS) return
        fail(::grants, "must hold at most $MAX_GRANTS grants", ViolationCodes.TOO_MANY_GRANTS)
    }

    internal fun grantsOf(principal: Principal): List<Grant> = grants.filter { grant ->
        grant.principal == principal.id || grant.role?.let(principal::hasRole) == true
    }

    override fun toString(): String = "Access(${grants.size} grants)"

    /**
     * The limits of the access.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most grants.
         *
         * @since 1.0.0
         */
        public const val MAX_GRANTS: Int = 1_024
    }
}
