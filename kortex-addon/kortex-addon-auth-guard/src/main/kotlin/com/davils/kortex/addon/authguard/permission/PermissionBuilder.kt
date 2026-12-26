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
 * Describes a permission.
 *
 * Not thread-safe.
 *
 * @property name the name of the permission.
 * @since 1.0.0
 */
@DavilsDsl
public class PermissionBuilder internal constructor(public val name: String) :
    ValidatingBuilder<PermissionDescription>() {
    private val known: MutableMap<String, AttributeKind> = mutableMapOf()

    /**
     * Names the description in the messages about its problems.
     *
     * @since 1.0.0
     */
    override val subject: String get() = "permission"

    /**
     * What an administrator reads; the name unless told otherwise.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var title: String = name
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * More about it, if the title does not say enough.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var description: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The type of the resources it is about, such as `account`; none by default.
     *
     * An operation that asks for the permission lets in who has it for any resource or value, and the agent has to
     * check the one it is about with [Permissions.check]. Without a resource and an [attribute], the operation decides
     * alone.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var resource: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether it needs fresher rights than others; `false` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isCritical: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Declares a value a condition may compare.
     *
     * @param name the name of the value.
     * @param kind what the value is.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun attribute(name: String, kind: AttributeKind) {
        checkOpen()
        known[name] = kind
    }

    override fun assemble(): PermissionDescription = PermissionDescription(
        name = name,
        title = title,
        description = description,
        resource = resource,
        isCritical = isCritical,
        known = known,
    )
}
