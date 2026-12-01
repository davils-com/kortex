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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kron.core.JobId
import kotlin.time.Instant

/**
 * What the plugin [Scheduling] tells about the coordination of its jobs, on the topic [TOPIC] of the event bus of
 * the service; the scheduler itself tells about its jobs on the topic of kron.
 *
 * @since 1.0.0
 */
public sealed interface SchedulingEvent : Event {
    /**
     * A fire of a coordinated job did not run on this instance.
     *
     * @property id the job.
     * @property scheduledAt when the fire was due.
     * @property reason why it did not run.
     * @since 1.0.0
     */
    public class Skipped internal constructor(
        public val id: JobId,
        public val scheduledAt: Instant,
        public val reason: SkipReason,
    ) : SchedulingEvent {
        override fun toString(): String = "Skipped(${id.value}, scheduledAt=$scheduledAt, reason=$reason)"
    }

    /**
     * The instance took or lost the lead of the scheduler.
     *
     * @property isLeading whether the instance leads now.
     * @since 1.0.0
     */
    public class LeadChanged internal constructor(public val isLeading: Boolean) : SchedulingEvent {
        override fun toString(): String = "LeadChanged(leading=$isLeading)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic every scheduler of the plugin publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<SchedulingEvent> = TopicKey("kortex.scheduling")
    }
}
