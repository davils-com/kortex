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
 * Whether a registration asks for an identifier.
 *
 * @since 1.0.0
 */
public enum class Presence {
    /**
     * The user has to give one.
     *
     * @since 1.0.0
     */
    Required,

    /**
     * The user may give one.
     *
     * @since 1.0.0
     */
    Optional,

    /**
     * It is not asked for, and one that is sent is refused.
     *
     * @since 1.0.0
     */
    Off,
}
