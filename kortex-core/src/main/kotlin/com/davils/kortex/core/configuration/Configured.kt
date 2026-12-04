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

package com.davils.kortex.core.configuration

/**
 * The configuration of a plugin prepared from its section: the steps that set its builder, ready to be applied inside
 * [com.davils.kortex.core.ServiceBuilder.install], created by [Section.prepare].
 *
 * Immutable; applying it twice to two builders sets both the same way.
 *
 * @param B the builder of the configuration of the plugin.
 * @property section the id of the section it was prepared from.
 * @param steps the steps that set the builder, in their order.
 * @since 1.0.0
 */
public class Configured<in B> internal constructor(
    public val section: String,
    private val steps: List<B.() -> Unit>,
) {
    /**
     * Sets [builder] as the section describes. What the caller sets on the builder afterwards overrides the section.
     *
     * @param builder the builder of the plugin, still open.
     * @throws IllegalStateException if the builder was already evaluated.
     * @since 1.0.0
     */
    public fun applyTo(builder: B) {
        steps.forEach { step -> builder.step() }
    }

    /**
     * Shows the section and the number of steps.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Configured(section=$section, steps=${steps.size})"
}
