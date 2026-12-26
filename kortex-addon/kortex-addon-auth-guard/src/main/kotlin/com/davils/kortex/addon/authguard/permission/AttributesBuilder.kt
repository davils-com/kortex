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
import java.math.BigDecimal

/**
 * Collects the values of a call that the conditions of a tenant compare.
 *
 * Not thread-safe.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AttributesBuilder internal constructor() {
    private val values: MutableMap<String, Attribute> = mutableMapOf()

    /**
     * Tells a text.
     *
     * @param name the name of the attribute, as the permission declares it.
     * @param value the text.
     * @since 1.0.0
     */
    public fun attribute(name: String, value: String) {
        values[name] = Attribute.Text(value)
    }

    /**
     * Tells a number.
     *
     * @param name the name of the attribute, as the permission declares it.
     * @param value the number.
     * @since 1.0.0
     */
    public fun attribute(name: String, value: BigDecimal) {
        values[name] = Attribute.Number(value)
    }

    /**
     * Tells a whole number.
     *
     * @param name the name of the attribute, as the permission declares it.
     * @param value the number.
     * @since 1.0.0
     */
    public fun attribute(name: String, value: Long) {
        attribute(name, BigDecimal.valueOf(value))
    }

    /**
     * Tells yes or no.
     *
     * @param name the name of the attribute, as the permission declares it.
     * @param isSet whether it is yes.
     * @since 1.0.0
     */
    public fun attribute(name: String, isSet: Boolean) {
        values[name] = Attribute.Flag(isSet)
    }

    internal fun assemble(): Map<String, Attribute> = values.toMap()
}
