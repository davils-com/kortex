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
 * What the addon [Postgres] does with the schema of the application, the outbox and the coordination when the service
 * starts.
 *
 * @since 1.0.0
 */
public enum class MigrationMode {
    /**
     * The pending migrations run; one instance runs them while the others wait. The service does not start when one
     * fails or when a migration that ran was changed or removed.
     *
     * @since 1.0.0
     */
    Migrate,

    /**
     * Nothing runs. The service does not start when a migration is pending, was changed or was removed, for a schema
     * that a deployment step migrates.
     *
     * @since 1.0.0
     */
    Validate,

    /**
     * Nothing runs and nothing is checked.
     *
     * @since 1.0.0
     */
    Off,
}
