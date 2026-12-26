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

/**
 * Why [Jobs] refused what it was asked for.
 *
 * @since 1.0.0
 */
public sealed interface JobRefusal {
    /**
     * The job was cancelled or withdrawn.
     *
     * @since 1.0.0
     */
    public object Unknown : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Unknown`.
         * @since 1.0.0
         */
        override fun toString(): String = "Unknown"
    }

    /**
     * A job of this id exists.
     *
     * @since 1.0.0
     */
    public object Duplicate : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Duplicate`.
         * @since 1.0.0
         */
        override fun toString(): String = "Duplicate"
    }

    /**
     * The service holds as many jobs as it may.
     *
     * @since 1.0.0
     */
    public object Full : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Full`.
         * @since 1.0.0
         */
        override fun toString(): String = "Full"
    }

    /**
     * The service stops.
     *
     * @since 1.0.0
     */
    public object Closed : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Closed`.
         * @since 1.0.0
         */
        override fun toString(): String = "Closed"
    }

    /**
     * The configuration switched the job off.
     *
     * @since 1.0.0
     */
    public object Disabled : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Disabled`.
         * @since 1.0.0
         */
        override fun toString(): String = "Disabled"
    }

    /**
     * Another instance runs the exclusive jobs, or the job is not scheduled yet.
     *
     * @since 1.0.0
     */
    public object Standby : JobRefusal {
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
    public object Completed : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Completed`.
         * @since 1.0.0
         */
        override fun toString(): String = "Completed"
    }

    /**
     * The job is exclusive, but nothing coordinates the instances of the service.
     *
     * @since 1.0.0
     */
    public object Uncoordinated : JobRefusal {
        /**
         * Shows the name.
         *
         * @return `Uncoordinated`.
         * @since 1.0.0
         */
        override fun toString(): String = "Uncoordinated"
    }
}
