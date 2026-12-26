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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authguard.ViolationCodes

private const val LONGEST_NAME: Int = 200
private const val LONGEST_WORD: Int = 100
private const val LONGEST_TEXT: Int = 1_000
private const val MOST_ATTRIBUTES: Int = 50
private val names: Regex = Regex("[a-z0-9_-]+(?:\\.[a-z0-9_-]+)*")
private val words: Regex = Regex("[A-Za-z][A-Za-z0-9_-]{0,${LONGEST_WORD - 1}}")

/**
 * A permission an agent asks for, which an administrator of a tenant finds in the roles.
 *
 * Immutable and thread-safe.
 *
 * @property name the name, such as `payment.refund`.
 * @property title what an administrator reads.
 * @property description more about it, if the title does not say enough.
 * @property resource the type of the resources it is about; `null` if it is about the tenant as a whole.
 * @property isCritical whether it needs rights that are no older than [com.davils.kortex.addon.authguard.AuthGuardModel.criticalOutageTime].
 * @param known the values a condition may compare.
 * @since 1.0.0
 */
public class PermissionDescription internal constructor(
    public val name: String,
    public val title: String,
    public val description: String?,
    public val resource: String?,
    public val isCritical: Boolean,
    known: Map<String, AttributeKind>,
) : Validatable {
    /**
     * The values a condition may compare, by their names.
     *
     * @since 1.0.0
     */
    public val attributes: Map<String, AttributeKind> = known.immutableMap()

    /**
     * Requires names other parts can read and a title.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val isNamed = name.length <= LONGEST_NAME && names.matches(name)
        if (!isNamed) fail(::name, "must be words of a-z, 0-9, _ and - with dots", ViolationCodes.INVALID_PERMISSION)
        val isShort = title.length <= LONGEST_NAME && description.orEmpty().length <= LONGEST_TEXT
        val isTitled = title.isNotBlank() && isShort
        if (!isTitled) fail(::title, "must say in short what it allows", ViolationCodes.INVALID_PERMISSION)
        val isTyped = resource == null || words.matches(resource)
        if (!isTyped) fail(::resource, "must be a word", ViolationCodes.INVALID_PERMISSION)
        val areWords = attributes.size <= MOST_ATTRIBUTES && attributes.keys.all(words::matches)
        if (!areWords) fail(::attributes, "must be at most $MOST_ATTRIBUTES words", ViolationCodes.INVALID_PERMISSION)
    }

    /**
     * Shows the name.
     *
     * @return the permission as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PermissionDescription($name, resource=${resource ?: "none"}, isCritical=$isCritical)"
}
