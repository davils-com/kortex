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

package com.davils.kortex.addon.authservice

/**
 * What a field of the registration holds.
 *
 * @since 1.0.0
 */
public enum class FieldKind {
    /**
     * A line of text; the limits of the field count its characters.
     *
     * @since 1.0.0
     */
    Text,

    /**
     * A mail address.
     *
     * @since 1.0.0
     */
    Email,

    /**
     * A phone number with its country, such as `+49301234567`.
     *
     * @since 1.0.0
     */
    Phone,

    /**
     * A day as `2026-12-26`.
     *
     * @since 1.0.0
     */
    Date,

    /**
     * A whole number; the limits of the field bound it.
     *
     * @since 1.0.0
     */
    Number,

    /**
     * One of the options of the field.
     *
     * @since 1.0.0
     */
    Choice,

    /**
     * Yes or no.
     *
     * @since 1.0.0
     */
    Flag,

    /**
     * The consent to a text, stored with the version of the text and the time.
     *
     * @since 1.0.0
     */
    Consent,
}
