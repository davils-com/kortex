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

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText

/**
 * Why a [Section] could not be prepared: every problem of the section at once.
 *
 * @property section the id of the section, such as `etcd`.
 * @param problems the problems, at least one.
 * @since 1.0.0
 */
public class SectionFailure(public val section: String, problems: List<SectionProblem>) {
    /**
     * The problems, at least one.
     *
     * @since 1.0.0
     */
    public val problems: List<SectionProblem> = problems.immutableList()

    private val facts: List<Any> get() = listOf(section, this.problems)

    /**
     * Compares the section and its problems.
     *
     * @param other the other object.
     * @return `true` if [other] is the same failure.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is SectionFailure && facts == other.facts

    /**
     * Hashes the section and its problems.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section, escaped, and its problems.
     *
     * @return the failure as text.
     * @since 1.0.0
     */
    override fun toString(): String = "SectionFailure(section=${SafeText.quoted(section)}, problems=$problems)"
}
