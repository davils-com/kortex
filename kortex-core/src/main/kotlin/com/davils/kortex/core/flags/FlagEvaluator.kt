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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.core.flags

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * Evaluates the flags of a service against the definitions its [FlagSource]s delivered last; the instance of the
 * plugin [Flags].
 *
 * Thread-safe and lock-free: an evaluation never suspends, never blocks and never fails. A flag without a definition,
 * without an applying rule and fallback, or whose chosen value its kind cannot read takes its default; the last case
 * counts as an error.
 *
 * @property context where this instance evaluates by default.
 * @since 1.0.0
 */
public class FlagEvaluator internal constructor(public val context: FlagContext) {
    private val definitions: AtomicReference<Map<String, FlagDefinition>> = AtomicReference(emptyMap())
    private val evaluated: AtomicLong = AtomicLong(0L)
    private val failed: AtomicLong = AtomicLong(0L)

    /**
     * The evaluations so far.
     *
     * @since 1.0.0
     */
    public val evaluations: Long get() = evaluated.load()

    /**
     * The evaluations so far whose chosen value the kind of the flag could not read.
     *
     * @since 1.0.0
     */
    public val errors: Long get() = failed.load()

    /**
     * Returns the value of [flag] for [context].
     *
     * @param T the type of the value.
     * @param flag the flag.
     * @param context where it is evaluated; the [context] of this instance by default.
     * @return the value.
     * @since 1.0.0
     */
    public fun <T : Any> valueOf(flag: Flag<T>, context: FlagContext = this.context): T {
        evaluated.incrementAndFetch()
        val definition = definitions.load()[flag.name]
        val text = definition?.valueFor(context) ?: return flag.default
        val value = flag.read(text)
        if (value == null) failed.incrementAndFetch()
        return value ?: flag.default
    }

    /**
     * Returns the value of [flag] for [subject] on this instance.
     *
     * @param T the type of the value.
     * @param flag the flag.
     * @param subject what the evaluation is for, such as a user.
     * @return the value.
     * @since 1.0.0
     */
    public fun <T : Any> valueOf(flag: Flag<T>, subject: String): T = valueOf(flag, context.about(subject))

    internal fun update(found: Collection<FlagDefinition>) {
        val kept = found.take(MAX_FLAGS)
        definitions.store(kept.associateBy { definition -> definition.name })
    }

    override fun toString(): String = "FlagEvaluator(${definitions.load().size} flags)"

    /**
     * The limits of the evaluator.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most definitions an evaluator holds; later ones are left out.
         *
         * @since 1.0.0
         */
        public const val MAX_FLAGS: Int = 1_024
    }
}
