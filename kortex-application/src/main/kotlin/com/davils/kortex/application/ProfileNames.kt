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

package com.davils.kortex.application

/**
 * The profiles an application knows by name. Any other lower-case kebab name is a profile of the application, such as
 * `staging`, whose files lie next to the others as `application.staging.yaml`.
 *
 * @since 1.0.0
 */
public object ProfileNames {
    /**
     * The profile of production, which refuses the profile [MOCK], a section that turns TLS off and a secret written
     * as plain text instead of a reference.
     *
     * @since 1.0.0
     */
    public const val PRODUCTION: String = "production"

    /**
     * The profile that asks for the mock variants of the services an application binds, such as through the
     * profile of a container of kontext.
     *
     * @since 1.0.0
     */
    public const val MOCK: String = "mock"
}
