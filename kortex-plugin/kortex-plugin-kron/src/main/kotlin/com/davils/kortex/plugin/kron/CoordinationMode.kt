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

package com.davils.kortex.plugin.kron

/**
 * Whether the coordinated jobs of a scheduler run on one instance of the service only.
 *
 * @since 1.0.0
 */
public enum class CoordinationMode {
    /**
     * Coordinates through the coordination of the service when it has one, such as in a mesh, and runs every job
     * on every instance otherwise.
     *
     * @since 1.0.0
     */
    AUTOMATIC,

    /**
     * Coordinates through the coordination of the service and fails the start of a service that has none.
     *
     * @since 1.0.0
     */
    REQUIRED,

    /**
     * Runs every job on every instance, even when the service could coordinate.
     *
     * @since 1.0.0
     */
    LOCAL,
}
