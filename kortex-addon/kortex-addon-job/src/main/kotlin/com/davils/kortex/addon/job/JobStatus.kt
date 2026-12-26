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

import kotlin.time.Instant

/**
 * What a job does on this instance.
 *
 * @since 1.0.0
 */
public sealed interface JobStatus {
    /**
     * The job waits for its next run.
     *
     * @property next when it runs next.
     * @since 1.0.0
     */
    public class Waiting internal constructor(public val next: Instant) : JobStatus {
        /**
         * Compares the next run.
         *
         * @param other the other object.
         * @return `true` if [other] waits for the same instant.
         * @since 1.0.0
         */
        override fun equals(other: Any?): Boolean = other is Waiting && other.next == next

        /**
         * Hashes the next run.
         *
         * @return the hash code.
         * @since 1.0.0
         */
        override fun hashCode(): Int = next.hashCode()

        /**
         * Shows the next run.
         *
         * @return the status as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Waiting($next)"
    }

    /**
     * The job is not scheduled yet: the service still starts, or the state of an exclusive job cannot be read.
     *
     * @since 1.0.0
     */
    public object Pending : JobStatus {
        /**
         * Shows the name.
         *
         * @return `Pending`.
         * @since 1.0.0
         */
        override fun toString(): String = "Pending"
    }

    /**
     * The job runs.
     *
     * @since 1.0.0
     */
    public object Running : JobStatus {
        /**
         * Shows the name.
         *
         * @return `Running`.
         * @since 1.0.0
         */
        override fun toString(): String = "Running"
    }

    /**
     * The job is paused; it runs only when asked to.
     *
     * @since 1.0.0
     */
    public object Paused : JobStatus {
        /**
         * Shows the name.
         *
         * @return `Paused`.
         * @since 1.0.0
         */
        override fun toString(): String = "Paused"
    }

    /**
     * The configuration switched the job off.
     *
     * @since 1.0.0
     */
    public object Disabled : JobStatus {
        /**
         * Shows the name.
         *
         * @return `Disabled`.
         * @since 1.0.0
         */
        override fun toString(): String = "Disabled"
    }

    /**
     * Another instance runs this exclusive job.
     *
     * @since 1.0.0
     */
    public object Standby : JobStatus {
        /**
         * Shows the name.
         *
         * @return `Standby`.
         * @since 1.0.0
         */
        override fun toString(): String = "Standby"
    }

    /**
     * The job has no further run.
     *
     * @since 1.0.0
     */
    public object Completed : JobStatus {
        /**
         * Shows the name.
         *
         * @return `Completed`.
         * @since 1.0.0
         */
        override fun toString(): String = "Completed"
    }
}
