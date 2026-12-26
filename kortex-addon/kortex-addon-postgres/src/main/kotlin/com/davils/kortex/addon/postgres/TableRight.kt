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

package com.davils.kortex.addon.postgres

/**
 * What the account of a service may do with a table of a [SchemaPart].
 *
 * @since 1.0.0
 */
public enum class TableRight {
    /**
     * Reads rows.
     *
     * @since 1.0.0
     */
    Select,

    /**
     * Adds rows. A table with this right and [Select] alone only grows, such as a trail of what happened.
     *
     * @since 1.0.0
     */
    Insert,

    /**
     * Changes rows.
     *
     * @since 1.0.0
     */
    Update,

    /**
     * Removes rows.
     *
     * @since 1.0.0
     */
    Delete,
}
