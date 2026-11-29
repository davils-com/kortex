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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes who may do what in the store over the network.
 *
 * ```
 * access {
 *     allow("spiffe://prod.example/service/orders") {
 *         read(KeyRange.Prefix(Key.of("/orders/")))
 *         write(KeyRange.Prefix(Key.of("/orders/")))
 *     }
 *     allowRole("store-admin") {
 *         read(KeyRange.All)
 *         isCompactAllowed = true
 *     }
 * }
 * ```
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every call throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AccessBuilder internal constructor() : ValidatingBuilder<Access>() {
    private val grants: MutableList<Grant> = mutableListOf()

    override val subject: String get() = "access"

    /**
     * Grants a principal what [block] describes.
     *
     * @param principal the id of the principal, such as its SPIFFE id.
     * @param block the grant.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun allow(principal: String, block: GrantBuilder.() -> Unit) {
        collect(
            target = grants,
            builder = GrantBuilder(principal = principal, role = null),
            property = ::grants,
            block = block,
        )
    }

    /**
     * Grants every principal of a role what [block] describes.
     *
     * @param role the role.
     * @param block the grant.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun allowRole(role: String, block: GrantBuilder.() -> Unit) {
        collect(
            target = grants,
            builder = GrantBuilder(principal = null, role = role),
            property = ::grants,
            block = block,
        )
    }

    override fun assemble(): Access = Access(grants.toList())
}
