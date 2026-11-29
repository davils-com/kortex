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

package com.davils.kortex.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * The limits every service of Kortex is held to.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The longest name of a service: a label of the domain name system, as the name of a service in Kubernetes.
     *
     * @since 1.0.0
     */
    public const val MAX_SERVICE_NAME_LENGTH: Int = 63

    /**
     * The longest version of a service, in characters of its semantic version.
     *
     * @since 1.0.0
     */
    public const val MAX_VERSION_LENGTH: Int = 128

    /**
     * The longest name of a plugin.
     *
     * @since 1.0.0
     */
    public const val MAX_PLUGIN_NAME_LENGTH: Int = 63

    /**
     * The longest `tracestate` that is carried on, in characters, as the Trace Context of the W3C allows.
     *
     * @since 1.0.0
     */
    public const val MAX_TRACESTATE_LENGTH: Int = 512

    /**
     * The most members of a `tracestate` that is carried on.
     *
     * @since 1.0.0
     */
    public const val MAX_TRACESTATE_MEMBERS: Int = 32

    /**
     * The longest deadline a caller may hand to a service; a longer one is cut to it.
     *
     * @since 1.0.0
     */
    public val MAX_DEADLINE: Duration = 1.hours
}
