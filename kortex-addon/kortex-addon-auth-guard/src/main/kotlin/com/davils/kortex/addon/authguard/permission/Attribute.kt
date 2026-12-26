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

import java.math.BigDecimal

/**
 * A value of a call that a condition compares, such as the amount of a payment.
 *
 * Immutable and thread-safe.
 *
 * @since 1.0.0
 */
public sealed interface Attribute {
    /**
     * What the value is.
     *
     * @since 1.0.0
     */
    public val kind: AttributeKind

    /**
     * A text.
     *
     * @property value the text.
     * @since 1.0.0
     */
    public class Text(public val value: String) : Attribute {
        /**
         * Always [AttributeKind.Text].
         *
         * @since 1.0.0
         */
        override val kind: AttributeKind get() = AttributeKind.Text

        /**
         * Shows that there is a text, not which one.
         *
         * @return the kind as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Text"
    }

    /**
     * A number.
     *
     * @property value the number.
     * @since 1.0.0
     */
    public class Number(public val value: BigDecimal) : Attribute {
        /**
         * Always [AttributeKind.Number].
         *
         * @since 1.0.0
         */
        override val kind: AttributeKind get() = AttributeKind.Number

        /**
         * Shows that there is a number, not which one.
         *
         * @return the kind as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Number"
    }

    /**
     * Yes or no.
     *
     * @property isSet whether it is yes.
     * @since 1.0.0
     */
    public class Flag(public val isSet: Boolean) : Attribute {
        /**
         * Always [AttributeKind.Flag].
         *
         * @since 1.0.0
         */
        override val kind: AttributeKind get() = AttributeKind.Flag

        /**
         * Shows that there is a flag, not which one.
         *
         * @return the kind as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Flag"
    }
}
