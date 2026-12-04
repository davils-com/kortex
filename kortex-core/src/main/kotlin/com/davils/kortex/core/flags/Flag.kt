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
 * A feature flag of a service: a named value of type [T] that the rules of a [FlagDefinition] choose while the
 * service runs, and [default] whenever no definition, no rule or no valid value applies. Read it through
 * [FlagEvaluator.valueOf].
 *
 * Immutable and thread-safe. Its [toString] names the flag only.
 *
 * @param T the type of the value: a [Boolean], an [Int] or a [String].
 * @property name the name of the flag, a label of up to 63 lowercase letters, digits and hyphens.
 * @property default the value when nothing else applies.
 * @param parse reads a value of the flag from the text a rule names, or returns `null` when it cannot.
 * @since 1.0.0
 */
public class Flag<T : Any> private constructor(
    public val name: String,
    public val default: T,
    private val parse: (String) -> T?,
) {
    init {
        require(NAME.matches(name)) { NAME_RULE }
    }

    internal fun read(text: String): T? = parse(text)

    override fun toString(): String = "Flag($name)"

    /**
     * The kinds of flags.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most variants of a flag made by [variant].
         *
         * @since 1.0.0
         */
        public const val MAX_VARIANTS: Int = 8

        private const val NAME_RULE: String =
            "The name of a flag is a label of up to 63 lowercase letters, digits and hyphens"
        private val NAME: Regex = Regex("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?")

        /**
         * A flag that is on or off; a rule names `true` or `false`.
         *
         * @param name the name of the flag.
         * @param default the value when nothing else applies.
         * @return the flag.
         * @throws IllegalArgumentException when [name] is not a label.
         * @since 1.0.0
         */
        public fun bool(name: String, default: Boolean): Flag<Boolean> =
            Flag(name = name, default = default, parse = String::toBooleanStrictOrNull)

        /**
         * A flag that is a whole number; a rule names it in decimal.
         *
         * @param name the name of the flag.
         * @param default the value when nothing else applies.
         * @return the flag.
         * @throws IllegalArgumentException when [name] is not a label.
         * @since 1.0.0
         */
        public fun int(name: String, default: Int): Flag<Int> =
            Flag(name = name, default = default, parse = String::toIntOrNull)

        /**
         * A flag that is a text; a rule names it as it is.
         *
         * @param name the name of the flag.
         * @param default the value when nothing else applies.
         * @return the flag.
         * @throws IllegalArgumentException when [name] is not a label.
         * @since 1.0.0
         */
        public fun text(name: String, default: String): Flag<String> =
            Flag(name = name, default = default, parse = { text -> text })

        /**
         * A flag that is one of up to [MAX_VARIANTS] [variants]; a rule that names another one is an error.
         *
         * @param name the name of the flag.
         * @param default the value when nothing else applies, one of [variants].
         * @param variants the values the flag may take.
         * @return the flag.
         * @throws IllegalArgumentException when [name] is not a label, [default] is not a variant or there are more
         *   than [MAX_VARIANTS] variants.
         * @since 1.0.0
         */
        public fun variant(name: String, default: String, variants: Set<String>): Flag<String> {
            require(default in variants) { "The default of a flag must be one of its variants" }
            require(variants.size <= MAX_VARIANTS) { "A flag has at most $MAX_VARIANTS variants" }
            val known = variants.toSet()
            return Flag(name = name, default = default, parse = { text -> text.takeIf { found -> found in known } })
        }
    }
}
