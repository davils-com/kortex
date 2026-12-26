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

package com.davils.kortex.addon.authguard

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [AuthGuard] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A duration is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.auth.guard.invalid-duration")

    /**
     * A name breaks the rule of its kind.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.auth.guard.invalid-name")

    /**
     * A network is none.
     *
     * @since 1.0.0
     */
    public val INVALID_NETWORK: ViolationCode = ViolationCode("kortex.auth.guard.invalid-network")

    /**
     * A permission or a scope of the catalog is not usable.
     *
     * @since 1.0.0
     */
    public val INVALID_PERMISSION: ViolationCode = ViolationCode("kortex.auth.guard.invalid-permission")
}
