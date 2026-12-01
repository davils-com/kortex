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
 * Why a call of a [Coordination] was refused. Every failure is a value.
 *
 * @since 1.0.0
 */
public sealed interface CoordinationFailure {
    /**
     * The fence no longer holds the lease; another tenure began.
     *
     * @since 1.0.0
     */
    public object Fenced : CoordinationFailure {
        override fun toString(): String = "Fenced"
    }

    /**
     * A name, a key, a value or a duration breaks its rule.
     *
     * @since 1.0.0
     */
    public object Invalid : CoordinationFailure {
        override fun toString(): String = "Invalid"
    }

    /**
     * The caller may not coordinate.
     *
     * @since 1.0.0
     */
    public object Denied : CoordinationFailure {
        override fun toString(): String = "Denied"
    }

    /**
     * A write reached its store, but whether it took effect is unknown; it is not repeated.
     *
     * @since 1.0.0
     */
    public object Indeterminate : CoordinationFailure {
        override fun toString(): String = "Indeterminate"
    }

    /**
     * The coordination cannot act now; nothing took effect.
     *
     * @since 1.0.0
     */
    public object Unavailable : CoordinationFailure {
        override fun toString(): String = "Unavailable"
    }
}
