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

package com.davils.kortex.agent

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The codes of the violations of a description of the agent.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * Something the agent needs is not named.
     *
     * @since 1.0.0
     */
    public val MISSING: ViolationCode = ViolationCode("kortex.agent.missing")

    /**
     * A name does not have the form it must have, such as a service that is no lower-case label.
     *
     * @since 1.0.0
     */
    public val INVALID: ViolationCode = ViolationCode("kortex.agent.invalid")

    /**
     * A duration is out of its range.
     *
     * @since 1.0.0
     */
    public val OUT_OF_RANGE: ViolationCode = ViolationCode("kortex.agent.out-of-range")
}
