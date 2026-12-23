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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the description of a service reports, next to those of Kaddon and Knot.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A block replaced a value that the service sets itself, such as the shutdown of its host.
     *
     * @since 1.0.0
     */
    public val RESERVED: ViolationCode = ViolationCode("kortex.service.reserved")

    /**
     * The identity is declared in `kaddon { }` instead of in `kortex { }`.
     *
     * @since 1.0.0
     */
    public val MISPLACED_IDENTITY: ViolationCode = ViolationCode("kortex.service.misplaced-identity")
}
