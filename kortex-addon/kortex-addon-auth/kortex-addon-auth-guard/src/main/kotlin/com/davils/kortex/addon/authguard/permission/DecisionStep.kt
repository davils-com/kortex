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
import com.davils.kore.core.collection.immutableList

/**
 * What one rule of one role said about a call.
 *
 * Immutable and thread-safe.
 *
 * @property role the name of the role the caller has.
 * @property isDeny whether the rule forbids instead of allowing.
 * @property isMet whether the rule applies, or `null` if that could not be told.
 * @param unmetParts what kept the rule from applying.
 * @since 1.0.0
 */
public class DecisionStep internal constructor(
    public val role: String,
    public val isDeny: Boolean,
    public val isMet: Boolean?,
    unmetParts: List<String>,
) {
    /**
     * What kept the rule from applying: `resource`, or the kinds of the conditions.
     *
     * @since 1.0.0
     */
    public val unmet: List<String> = unmetParts.immutableList()

    /**
     * Shows the step.
     *
     * @return the step as text.
     * @since 1.0.0
     */
    override fun toString(): String = "DecisionStep($role, isDeny=$isDeny, isMet=${isMet ?: "unknown"}, unmet=$unmet)"
}
