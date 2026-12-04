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

package com.davils.kortex.core.flags

/**
 * The rules of one [Flag]: the first rule that applies chooses its value, [fallback] applies when none does, and the
 * default of the flag when there is no fallback either.
 *
 * Immutable and thread-safe. Its [toString] never shows a value.
 *
 * @property name the name of the flag.
 * @property salt what the buckets of the shares of its rules are drawn with, so that two flags draw apart.
 * @property rules the rules, in order.
 * @property fallback the value when no rule applies, or `null` for the default of the flag.
 * @since 1.0.0
 */
public class FlagDefinition(
    public val name: String,
    public val salt: String,
    public val rules: List<FlagRule>,
    public val fallback: String? = null,
) {
    private val facts: List<Any?> get() = listOf(name, salt, rules, fallback)

    internal fun valueFor(context: FlagContext): String? {
        val rule = rules.firstOrNull { found -> found.matches(context, salt) }
        return rule?.value ?: fallback
    }

    override fun equals(other: Any?): Boolean = other is FlagDefinition && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "FlagDefinition($name, rules=${rules.size})"
}
