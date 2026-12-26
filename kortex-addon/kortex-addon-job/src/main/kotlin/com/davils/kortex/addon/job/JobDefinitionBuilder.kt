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

import com.davils.kontinuity.core.Stage
import com.davils.kontinuity.retry.RetryConfig
import com.davils.kontinuity.retry.RetryConfigBuilder
import com.davils.kontinuity.retry.retryConfig
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.addon.job.internal.JobTiming
import com.davils.kortex.addon.job.internal.JobWork
import com.davils.kron.core.JobId
import com.davils.kron.core.job.JobBuilder
import com.davils.kron.core.job.Misfire
import com.davils.kron.core.job.Overlap
import com.davils.kron.core.trigger.Trigger
import kotlin.time.Duration

/**
 * Describes a job of [Jobs].
 *
 * @param id the id of the job.
 * @param trigger when it runs.
 * @since 1.0.0
 */
@DavilsDsl
public class JobDefinitionBuilder internal constructor(private val id: JobId, private val trigger: Trigger) :
    ValidatingBuilder<JobDefinition>() {
    private val stages: MutableList<Stage> = mutableListOf()
    private var retry: RetryConfig? = null
    private var action: (suspend JobScope.() -> Unit)? = null

    override val subject: String get() = "job"

    /**
     * Whether one instance of the service runs the job; `true` by default. A job that is not exclusive runs on every
     * instance and keeps no state.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isExclusive: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What happens when a run is due while one is in flight; it is skipped by default. With any other choice a run
     * takes at most [Limits.MAX_WAITING_TIMEOUT], which bounds how many can wait.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var overlap: Overlap = Overlap.Skip
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What happens to a run that is later than [misfireThreshold], such as after an outage; it is caught up once by
     * default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var misfire: Misfire = Misfire.RunOnce
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How late a run may start before it counts as missed; a minute by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var misfireThreshold: Duration = JobBuilder.DEFAULT_MISFIRE_THRESHOLD
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How much later than due a run may start, at random, so that services do not all start at once; none by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var jitter: Duration = Duration.ZERO
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a run waits for a worker or for the run before it; five minutes by default. A run that waited longer
     * fails without having started.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxWait: Duration = Limits.DEFAULT_WAIT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a run takes at most, its retries included; [JobsBuilder.defaultTimeout] when it is `null`, the default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var timeout: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Repeats the action within a run when it fails, up to the timeout of the run. The action has to bear that.
     *
     * @param configure describes the retries, as Kontinuity takes it.
     * @throws com.davils.kore.core.validation.report.ValidationException if the description is not valid.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun retry(configure: RetryConfigBuilder.() -> Unit) {
        checkOpen()
        retry = retryConfig(configure = configure)
    }

    /**
     * Protects the action with stages of Kontinuity, such as a circuit breaker; the first one is the outermost, and the
     * retries of [retry] are around them all.
     *
     * @param stages the stages.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun stages(vararg stages: Stage) {
        checkOpen()
        this.stages += stages
    }

    /**
     * Describes what the job does. It has to end when its coroutine is cancelled: that is how a timeout, a stop of the
     * service and the loss of the leadership end it.
     *
     * @param block the action.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun action(block: suspend JobScope.() -> Unit) {
        checkOpen()
        action = block
    }

    override fun assemble(): JobDefinition = JobDefinition(
        id = id,
        trigger = trigger,
        isExclusive = isExclusive,
        timing = JobTiming(misfireThreshold = misfireThreshold, jitter = jitter, maxWait = maxWait, timeout = timeout),
        overlap = overlap,
        misfire = misfire,
        work = JobWork(stages = stages.toList(), retry = retry, action = action),
    )
}
