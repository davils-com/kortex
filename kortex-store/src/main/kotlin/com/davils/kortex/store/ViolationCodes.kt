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

package com.davils.kortex.store

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the store reports for its configuration.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A number or a duration is out of its range.
     *
     * @since 1.0.0
     */
    public val OUT_OF_RANGE: ViolationCode = ViolationCode("kortex.store.out-of-range")

    /**
     * A grant names no principal or role, or one that is blank or too long.
     *
     * @since 1.0.0
     */
    public val INVALID_GRANTEE: ViolationCode = ViolationCode("kortex.store.invalid-grantee")

    /**
     * A grant permits nothing.
     *
     * @since 1.0.0
     */
    public val NO_PERMISSION: ViolationCode = ViolationCode("kortex.store.no-permission")

    /**
     * The access names more grants than it may.
     *
     * @since 1.0.0
     */
    public val TOO_MANY_GRANTS: ViolationCode = ViolationCode("kortex.store.too-many-grants")
}
