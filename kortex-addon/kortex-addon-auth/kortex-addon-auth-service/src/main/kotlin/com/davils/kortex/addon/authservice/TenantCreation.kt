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
 * What became of a tenant that was to be created.
 *
 * @since 1.0.0
 */
public enum class TenantCreation {
    /**
     * The tenant exists now and can be used at once.
     *
     * @since 1.0.0
     */
    Created,

    /**
     * There is a tenant of this name already; nothing changed.
     *
     * @since 1.0.0
     */
    Taken,

    /**
     * The name breaks its rule.
     *
     * @since 1.0.0
     */
    Malformed,

    /**
     * The database did not answer; whether the tenant exists is not known, and it can be tried again.
     *
     * @since 1.0.0
     */
    Unavailable,
}
