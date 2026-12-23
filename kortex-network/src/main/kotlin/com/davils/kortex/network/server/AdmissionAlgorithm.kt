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

package com.davils.kortex.network.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How the admission of a listener finds how many calls it serves at once, from the time its handlers take; the
 * algorithms of kontinuity's adaptive concurrency limiter.
 *
 * @since 1.0.0
 */
@Serializable
public enum class AdmissionAlgorithm {
    /**
     * Compares the short-term with the long-term latency and grows the limit while they agree; the default, which
     * follows a capacity that changes.
     *
     * @since 1.0.0
     */
    @SerialName("gradient2")
    Gradient2,

    /**
     * Grows the limit by one while calls succeed and cuts it by a tenth when one is dropped.
     *
     * @since 1.0.0
     */
    @SerialName("aimd")
    Aimd,

    /**
     * Estimates the queue from the shortest latency it saw and keeps it short.
     *
     * @since 1.0.0
     */
    @SerialName("vegas")
    Vegas,

    /**
     * Keeps the initial limit and never changes it.
     *
     * @since 1.0.0
     */
    @SerialName("fixed")
    Fixed,
}
