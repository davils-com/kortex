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

package com.davils.kortex.testing

import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.version.SemanticVersion

/**
 * The identity a service of a test has unless the test names another.
 *
 * @since 1.0.0
 */
public object TestServiceDefaults {
    /**
     * The name of the service.
     *
     * @since 1.0.0
     */
    public const val NAME: String = "test-service"

    /**
     * The version of the service.
     *
     * @since 1.0.0
     */
    public val VERSION: SemanticVersion = SemanticVersion(major = 1, minor = 0, patch = 0)

    /**
     * The instance of the service, the same in every test.
     *
     * @since 1.0.0
     */
    public val INSTANCE: UuidV7 = UuidV7.parse("019ad1e0-0000-7000-8000-000000000000")
}
