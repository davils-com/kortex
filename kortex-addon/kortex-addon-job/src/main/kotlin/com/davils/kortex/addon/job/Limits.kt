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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.job

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.coordination.CoordinationNames
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The bounds of the addon [Jobs], which keep a wrong value from exhausting the service.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most jobs a service holds.
     *
     * @since 1.0.0
     */
    public const val MAX_JOBS: Int = 1_000

    /**
     * The jobs a service holds unless told otherwise.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_MAX_JOBS: Int = 256

    /**
     * The most runs at once.
     *
     * @since 1.0.0
     */
    public const val MAX_PARALLELISM: Int = 256

    /**
     * The runs at once unless told otherwise.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_PARALLELISM: Int = 4

    /**
     * The most failed runs in a row before a job degrades the health.
     *
     * @since 1.0.0
     */
    public const val MAX_FAILURE_THRESHOLD: Int = 1_000

    /**
     * The failed runs in a row that degrade the health unless told otherwise.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_FAILURE_THRESHOLD: Int = 3

    /**
     * The shortest interval between two runs of a job.
     *
     * @since 1.0.0
     */
    public val MIN_INTERVAL: Duration = 1.seconds

    /**
     * How long a run takes at most.
     *
     * @since 1.0.0
     */
    public val timeouts: ClosedRange<Duration> = 1.seconds..1.days

    /**
     * How long a run takes at most unless told otherwise.
     *
     * @since 1.0.0
     */
    public val DEFAULT_TIMEOUT: Duration = 15.minutes

    /**
     * How long a run takes at most when further runs of the same job wait for it or overlap with it.
     *
     * @since 1.0.0
     */
    public val MAX_WAITING_TIMEOUT: Duration = 1.hours

    /**
     * How long the runs in flight get to finish when the service stops.
     *
     * @since 1.0.0
     */
    public val drains: ClosedRange<Duration> = 1.seconds..5.minutes

    /**
     * How long the runs in flight get to finish unless told otherwise.
     *
     * @since 1.0.0
     */
    public val DEFAULT_DRAIN: Duration = 20.seconds

    /**
     * How long a run waits at most before it starts.
     *
     * @since 1.0.0
     */
    public val waits: ClosedRange<Duration> = 1.seconds..1.hours

    /**
     * How long a run waits at most before it starts unless told otherwise.
     *
     * @since 1.0.0
     */
    public val DEFAULT_WAIT: Duration = 5.minutes

    /**
     * The most jitter of a job.
     *
     * @since 1.0.0
     */
    public val MAX_JITTER: Duration = 1.hours

    /**
     * How long a lease lasts without a renewal.
     *
     * @since 1.0.0
     */
    public val ttls: ClosedRange<Duration> = CoordinationNames.ttls

    /**
     * How long a lease lasts without a renewal unless told otherwise.
     *
     * @since 1.0.0
     */
    public val DEFAULT_TTL: Duration = 30.seconds

    /**
     * How long the claim of a run is kept.
     *
     * @since 1.0.0
     */
    public val retentions: ClosedRange<Duration> = CoordinationNames.retentions

    /**
     * How long the claim of a run is kept unless told otherwise.
     *
     * @since 1.0.0
     */
    public val DEFAULT_RETENTION: Duration = 1.days
}
