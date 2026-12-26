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

package com.davils.kortex.addon.authguard.permission

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Declares what the operations of an agent ask a caller for. An operation that asks for anything else is refused, so
 * that a name with a typing error never opens a door.
 *
 * ```kotlin
 * permission("payment.refund") {
 *     title = "Refund a payment"
 *     resource = "account"
 *     attribute("amount", AttributeKind.Number)
 * }
 * scope("payment.read")
 * ```
 *
 * Not thread-safe.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class PermissionCatalogBuilder internal constructor() : ValidatingBuilder<PermissionCatalog>() {
    private val permissions: MutableList<PermissionDescription> = mutableListOf()
    private val known: MutableSet<String> = mutableSetOf()

    /**
     * Names the catalog in the messages about its problems.
     *
     * @since 1.0.0
     */
    override val subject: String get() = "permissions"

    /**
     * Declares a permission, which a caller needs a role for.
     *
     * @param name the name, such as `payment.refund`.
     * @param configure describes it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun permission(name: String, configure: PermissionBuilder.() -> Unit = {}) {
        collect(
            target = permissions,
            builder = PermissionBuilder(name),
            property = ::permissions,
            block = configure,
        )
    }

    /**
     * Declares a scope, which only the application of a caller needs; no role counts.
     *
     * @param name the name of the scope.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun scope(name: String) {
        checkOpen()
        known += name
    }

    override fun assemble(): PermissionCatalog = PermissionCatalog(described = permissions, known = known)
}
