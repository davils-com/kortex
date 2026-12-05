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

/**
 * Why a fire of a coordinated job did not run on an instance.
 *
 * @since 1.0.0
 */
public enum class SkipReason {
    /**
     * The instance does not lead the scheduler.
     *
     * @since 1.0.0
     */
    NOT_LEADING,

    /**
     * Another instance claimed the fire before.
     *
     * @since 1.0.0
     */
    TAKEN,

    /**
     * The instance lost the lead before it could claim the fire.
     *
     * @since 1.0.0
     */
    FENCED,

    /**
     * The claim reached the coordination, but whether it took effect is unknown; the fire is skipped rather than
     * risked twice.
     *
     * @since 1.0.0
     */
    INDETERMINATE,

    /**
     * The coordination could not be reached or refused the claim.
     *
     * @since 1.0.0
     */
    UNAVAILABLE,

    /**
     * The job is paused by the `paused` list of the section `scheduling` that a source of tuning, such as the control
     * plane, sent while the service runs; it fires again once the list no longer names it.
     *
     * @since 1.0.0
     */
    PAUSED,
}
