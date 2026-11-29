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

package com.davils.kortex.core

/**
 * Where a service is in its life.
 *
 * @since 1.0.0
 */
public enum class ServiceState {
    /**
     * Described, nothing started yet.
     *
     * @since 1.0.0
     */
    Created,

    /**
     * Its plugins are starting.
     *
     * @since 1.0.0
     */
    Starting,

    /**
     * Every plugin started.
     *
     * @since 1.0.0
     */
    Running,

    /**
     * Its coordinated shutdown runs.
     *
     * @since 1.0.0
     */
    Stopping,

    /**
     * Its coordinated shutdown finished and the scopes of its plugins are cancelled.
     *
     * @since 1.0.0
     */
    Stopped,

    /**
     * A plugin failed to start; every plugin that had started was stopped again.
     *
     * @since 1.0.0
     */
    Failed,
}
