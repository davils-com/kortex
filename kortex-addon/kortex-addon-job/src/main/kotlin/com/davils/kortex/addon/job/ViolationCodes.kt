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

package com.davils.kortex.addon.job

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Jobs] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A job has no action.
     *
     * @since 1.0.0
     */
    public val MISSING_ACTION: ViolationCode = ViolationCode("kortex.jobs.missing-action")

    /**
     * Two jobs have the same id.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_JOB: ViolationCode = ViolationCode("kortex.jobs.duplicate-job")

    /**
     * More jobs are declared than the service holds.
     *
     * @since 1.0.0
     */
    public val TOO_MANY_JOBS: ViolationCode = ViolationCode("kortex.jobs.too-many-jobs")

    /**
     * The id of a job is no job id, or too long for an exclusive job.
     *
     * @since 1.0.0
     */
    public val INVALID_ID: ViolationCode = ViolationCode("kortex.jobs.invalid-id")

    /**
     * A name breaks its rule.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.jobs.invalid-name")

    /**
     * A cron expression cannot be read.
     *
     * @since 1.0.0
     */
    public val INVALID_CRON: ViolationCode = ViolationCode("kortex.jobs.invalid-cron")

    /**
     * A time zone is not known.
     *
     * @since 1.0.0
     */
    public val INVALID_ZONE: ViolationCode = ViolationCode("kortex.jobs.invalid-zone")

    /**
     * A number is outside its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kortex.jobs.invalid-size")

    /**
     * A duration is outside its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.jobs.invalid-duration")

    /**
     * A mount is named without files that need it, or is missing although they do.
     *
     * @since 1.0.0
     */
    public val MOUNT_MISMATCH: ViolationCode = ViolationCode("kortex.jobs.mount-mismatch")
}
