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

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal

/**
 * The answer of one attempt to take or renew a lease, for the implementations of [Coordination] in Kortex.
 *
 * @since 1.0.0
 */
@DavilsInternal
public sealed interface Acquisition {
    /**
     * The holder holds the lease in the tenure of [fence].
     *
     * @property fence the fence of the tenure.
     * @since 1.0.0
     */
    public class Held(public val fence: Fence) : Acquisition {
        override fun toString(): String = "Held(${fence.token})"
    }

    /**
     * Another holder holds the lease.
     *
     * @since 1.0.0
     */
    public object Refused : Acquisition {
        override fun toString(): String = "Refused"
    }

    /**
     * The attempt can never succeed, such as for a name the coordination does not accept; the campaign fails.
     *
     * @since 1.0.0
     */
    public object Rejected : Acquisition {
        override fun toString(): String = "Rejected"
    }

    /**
     * The attempt failed; whether the holder still holds the lease is unknown.
     *
     * @since 1.0.0
     */
    public object Failed : Acquisition {
        override fun toString(): String = "Failed"
    }
}
