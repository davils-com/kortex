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

package com.davils.kortex.core.launch

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations of an [LaunchConfiguration].
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of the application is no lower-case kebab name.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.launch.invalid-name")

    /**
     * The application declares no version.
     *
     * @since 1.0.0
     */
    public val MISSING_VERSION: ViolationCode = ViolationCode("kortex.launch.missing-version")

    /**
     * Two sections share an id.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_SECTION: ViolationCode = ViolationCode("kortex.launch.duplicate-section")

    /**
     * Two resolvers of secrets share a scheme, or a resolver takes a scheme of the application.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_SCHEME: ViolationCode = ViolationCode("kortex.launch.duplicate-scheme")

    /**
     * The application describes no service.
     *
     * @since 1.0.0
     */
    public val MISSING_SERVICE: ViolationCode = ViolationCode("kortex.launch.missing-service")
}
