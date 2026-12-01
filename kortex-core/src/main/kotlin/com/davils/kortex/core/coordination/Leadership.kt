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

/**
 * Whether a holder holds a lease.
 *
 * @since 1.0.0
 */
public sealed interface Leadership {
    /**
     * The holder holds the lease in the tenure of [fence].
     *
     * @property fence the fence of the tenure.
     * @since 1.0.0
     */
    public class Leading(public val fence: Fence) : Leadership {
        override fun equals(other: Any?): Boolean = other is Leading && other.fence == fence

        override fun hashCode(): Int = fence.hashCode()

        override fun toString(): String = "Leading(${fence.token})"
    }

    /**
     * Another holder holds the lease, or the holder cannot prove that it still does.
     *
     * @since 1.0.0
     */
    public object Following : Leadership {
        override fun toString(): String = "Following"
    }
}
