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
 * Why a value of the registration is refused.
 *
 * @since 1.0.0
 */
public enum class FieldProblem {
    /**
     * The field is required and has no value.
     *
     * @since 1.0.0
     */
    Missing,

    /**
     * The registration has no such field.
     *
     * @since 1.0.0
     */
    Unknown,

    /**
     * The value is not of the kind of the field.
     *
     * @since 1.0.0
     */
    Malformed,

    /**
     * The value is shorter, longer, smaller or larger than the field allows.
     *
     * @since 1.0.0
     */
    OutOfRange,

    /**
     * The consent is required and was not given.
     *
     * @since 1.0.0
     */
    Declined,

    /**
     * The value has to be unique and another account has it.
     *
     * @since 1.0.0
     */
    Taken,

    /**
     * A [RegistrationCheck] of the application refuses the value.
     *
     * @since 1.0.0
     */
    Rejected,
}
