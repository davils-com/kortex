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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations of an [ApplicationConfiguration].
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of the application is no lower-case kebab name.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.application.invalid-name")

    /**
     * The version of the application is blank.
     *
     * @since 1.0.0
     */
    public val MISSING_VERSION: ViolationCode = ViolationCode("kortex.application.missing-version")

    /**
     * Two sections share an id.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_SECTION: ViolationCode = ViolationCode("kortex.application.duplicate-section")

    /**
     * Two resolvers of secrets share a scheme, or a resolver takes a scheme of the application.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_SCHEME: ViolationCode = ViolationCode("kortex.application.duplicate-scheme")

    /**
     * The application assembles no service.
     *
     * @since 1.0.0
     */
    public val MISSING_SERVICE: ViolationCode = ViolationCode("kortex.application.missing-service")
}
