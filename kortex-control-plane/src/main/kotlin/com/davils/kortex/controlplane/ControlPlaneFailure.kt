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

package com.davils.kortex.controlplane

/**
 * Why the control plane refused a call. Every failure is a value; none carries a resource a caller sent.
 *
 * @since 1.0.0
 */
public sealed interface ControlPlaneFailure {
    /**
     * The resource breaks a rule, such as a name that is not the one of the call or a resource that is too large.
     *
     * @since 1.0.0
     */
    public object Invalid : ControlPlaneFailure {
        override fun toString(): String = "Invalid"
    }

    /**
     * The caller may not do this; the control plane denies whatever a rule or a binding does not allow.
     *
     * @since 1.0.0
     */
    public object Denied : ControlPlaneFailure {
        override fun toString(): String = "Denied"
    }

    /**
     * The resource does not exist.
     *
     * @since 1.0.0
     */
    public object Missing : ControlPlaneFailure {
        override fun toString(): String = "Missing"
    }

    /**
     * The resource exists already, or was written since the resource version the call names.
     *
     * @since 1.0.0
     */
    public object Conflict : ControlPlaneFailure {
        override fun toString(): String = "Conflict"
    }

    /**
     * The control plane cannot act now, such as when its store has no leader.
     *
     * @since 1.0.0
     */
    public object Unavailable : ControlPlaneFailure {
        override fun toString(): String = "Unavailable"
    }
}
