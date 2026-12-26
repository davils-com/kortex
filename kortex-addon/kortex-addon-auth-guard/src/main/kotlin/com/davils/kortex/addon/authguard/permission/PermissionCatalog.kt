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

package com.davils.kortex.addon.authguard.permission

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.collection.immutableSet
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authguard.ViolationCodes

private const val MOST: Int = 1_000

/**
 * Everything the operations of an agent ask a caller for.
 *
 * Immutable and thread-safe.
 *
 * @param described the permissions.
 * @param known the scopes that are no permissions.
 * @since 1.0.0
 */
public class PermissionCatalog internal constructor(
    described: List<PermissionDescription>,
    known: Set<String>,
) : Validatable {
    /**
     * The permissions by their names.
     *
     * @since 1.0.0
     */
    public val permissions: Map<String, PermissionDescription> =
        described.associateBy(PermissionDescription::name).immutableMap()

    /**
     * The scopes that only the application needs, whatever the roles of the user are.
     *
     * @since 1.0.0
     */
    public val scopes: Set<String> = known.immutableSet()

    private val isUnique: Boolean = permissions.size == described.size && scopes.none(permissions::containsKey)

    /**
     * Requires every name to be there once and not to be a scope as well.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isUnique) fail(::permissions, "must name each of them once", ViolationCodes.INVALID_PERMISSION)
        val isFitting = permissions.size <= MOST
        if (!isFitting) fail(::permissions, "must be at most $MOST", ViolationCodes.INVALID_PERMISSION)
    }

    /**
     * Shows the names.
     *
     * @return the catalog as text.
     * @since 1.0.0
     */
    override fun toString(): String = "PermissionCatalog(permissions=${permissions.keys}, scopes=$scopes)"
}
