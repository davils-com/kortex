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
     * The registry holds an entry under the name that is no resource of its kind, such as after a write to etcd past
     * the control plane; [ControlPlaneEvent.EntryUnreadable] names it. Deleting it makes the name free again.
     *
     * @since 1.0.0
     */
    public object Unreadable : ControlPlaneFailure {
        override fun toString(): String = "Unreadable"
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
     * A write reached etcd, but whether it was applied is unknown, such as when the connection broke before the
     * answer arrived. The write is never repeated by the control plane; a caller reads the resource again before it
     * decides what to do.
     *
     * @since 1.0.0
     */
    public object Indeterminate : ControlPlaneFailure {
        override fun toString(): String = "Indeterminate"
    }

    /**
     * The control plane cannot act now, such as when etcd has no leader or cannot be reached.
     *
     * @since 1.0.0
     */
    public object Unavailable : ControlPlaneFailure {
        override fun toString(): String = "Unavailable"
    }

    /**
     * The page a continue token names is no longer held, such as after a minute or once too many lists were paged;
     * the caller lists again from the start.
     *
     * @since 1.0.0
     */
    public object Expired : ControlPlaneFailure {
        override fun toString(): String = "Expired"
    }

    /**
     * The caller holds as many watches on this instance of the control plane as it may; it tries again later.
     *
     * @since 1.0.0
     */
    public object Exhausted : ControlPlaneFailure {
        override fun toString(): String = "Exhausted"
    }
}
