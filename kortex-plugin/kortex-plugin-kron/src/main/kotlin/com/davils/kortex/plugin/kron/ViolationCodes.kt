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

package com.davils.kortex.plugin.kron

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Scheduling] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of the scheduler is not a name kron accepts or is too long to name a lease.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.plugin.kron.invalid-name")

    /**
     * A number or a duration is out of its range.
     *
     * @since 1.0.0
     */
    public val OUT_OF_RANGE: ViolationCode = ViolationCode("kortex.plugin.kron.out-of-range")

    /**
     * The name of the health indicator is not a name kollect accepts.
     *
     * @since 1.0.0
     */
    public val INVALID_INDICATOR: ViolationCode = ViolationCode("kortex.plugin.kron.invalid-indicator")

    /**
     * The id of a coordinated job is longer than [JobDefinition.MAX_COORDINATED_ID_LENGTH].
     *
     * @since 1.0.0
     */
    public val INVALID_JOB: ViolationCode = ViolationCode("kortex.plugin.kron.invalid-job")

    /**
     * The time zone of the section `scheduling` is no time zone.
     *
     * @since 1.0.0
     */
    public val INVALID_ZONE: ViolationCode = ViolationCode("kortex.plugin.kron.invalid-zone")
}
