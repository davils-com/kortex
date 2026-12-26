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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kron.core.JobId
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What the addon [Jobs] did, published on [TOPIC] of the event bus of the service. What happens to a single run is a
 * `JobEvent` of kron on its own topic.
 *
 * @since 1.0.0
 */
public sealed interface JobsEvent : Event {
    /**
     * This instance began or ceased to run the exclusive jobs.
     *
     * @property isLeading whether it runs them now.
     * @since 1.0.0
     */
    public class LeadershipChanged internal constructor(public val isLeading: Boolean) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "LeadershipChanged(isLeading=$isLeading)"
    }

    /**
     * The coordination refuses this instance for good, so that it never runs the exclusive jobs; it asks again.
     *
     * @property lease the lease it asked for.
     * @since 1.0.0
     */
    public class CampaignFailed internal constructor(public val lease: String) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "CampaignFailed(lease=$lease)"
    }

    /**
     * A run did not happen here because an instance claimed it before.
     *
     * @property id the id of the job.
     * @property scheduledAt when the run was due.
     * @since 1.0.0
     */
    public class Taken internal constructor(public val id: JobId, public val scheduledAt: Instant) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Taken(id=$id, scheduledAt=$scheduledAt)"
    }

    /**
     * A run did not happen because the coordination could not tell whether it had happened already.
     *
     * @property id the id of the job.
     * @property scheduledAt when the run was due.
     * @property failure why it could not tell.
     * @since 1.0.0
     */
    public class Unclaimed internal constructor(
        public val id: JobId,
        public val scheduledAt: Instant,
        public val failure: CoordinationFailure,
    ) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Unclaimed(id=$id, scheduledAt=$scheduledAt, failure=$failure)"
    }

    /**
     * A run did not happen because it had waited too long.
     *
     * @property id the id of the job.
     * @property scheduledAt when the run was due.
     * @property waited how long it had waited.
     * @since 1.0.0
     */
    public class Delayed internal constructor(
        public val id: JobId,
        public val scheduledAt: Instant,
        public val waited: Duration,
    ) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Delayed(id=$id, scheduledAt=$scheduledAt, waited=$waited)"
    }

    /**
     * The state of an exclusive job could not be read or kept. Until it is, a run that is missed during a change of the
     * leader is not caught up.
     *
     * @property id the id of the job.
     * @property operation what failed: `load`, `save`, `remove` or `decode`.
     * @property failure why, or `null` when the state cannot be decoded.
     * @since 1.0.0
     */
    public class StateFailed internal constructor(
        public val id: JobId,
        public val operation: String,
        public val failure: CoordinationFailure?,
    ) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "StateFailed(id=$id, operation=$operation, failure=${failure ?: "none"})"
    }

    /**
     * A job of another addon was refused.
     *
     * @property id the id of the job.
     * @property refusal why.
     * @since 1.0.0
     */
    public class Refused internal constructor(public val id: JobId, public val refusal: JobRefusal) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Refused(id=$id, refusal=$refusal)"
    }

    /**
     * The configuration changed a job while the service runs.
     *
     * @property id the id of the job.
     * @property tuning what holds now.
     * @since 1.0.0
     */
    public class Tuned internal constructor(public val id: JobId, public val tuning: JobTuningModel) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Tuned(id=$id, tuning=$tuning)"
    }

    /**
     * The configuration names a job that does not exist.
     *
     * @property name the id it names.
     * @since 1.0.0
     */
    public class Unmatched internal constructor(public val name: String) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Unmatched(name=$name)"
    }

    /**
     * The clock of the machine jumped, or the machine slept; the jobs were scheduled anew.
     *
     * @property delta how far it jumped.
     * @since 1.0.0
     */
    public class ClockJumped internal constructor(public val delta: Duration) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "ClockJumped(delta=$delta)"
    }

    /**
     * The service stopped while runs were still in flight; they were cancelled.
     *
     * @property timeout how long they had been given.
     * @since 1.0.0
     */
    public class Interrupted internal constructor(public val timeout: Duration) : JobsEvent {
        /**
         * Shows the event.
         *
         * @return the event as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Interrupted(timeout=$timeout)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the addon publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<JobsEvent> = TopicKey("kortex.jobs")
    }
}
