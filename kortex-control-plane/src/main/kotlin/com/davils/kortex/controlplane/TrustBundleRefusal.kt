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
 * Why the control plane does not take the trust bundle of a peered cell.
 *
 * @since 1.0.0
 */
public enum class TrustBundleRefusal {
    /**
     * The control plane has no federation roots, so it trusts no other cell.
     *
     * @since 1.0.0
     */
    MissingRoots,

    /**
     * The service of the control plane installs no clients, so it can reach no other cell.
     *
     * @since 1.0.0
     */
    MissingClients,

    /**
     * The authority of the peer did not answer in time, or not with a trust bundle.
     *
     * @since 1.0.0
     */
    Unreachable,

    /**
     * The authority of the peer answered and refused to hand out its bundle.
     *
     * @since 1.0.0
     */
    Refused,

    /**
     * The bundle is for the trust domain of this cell, or its certificates are not constrained to the trust domain
     * the peering names.
     *
     * @since 1.0.0
     */
    TrustDomain,

    /**
     * A certificate of the bundle does not chain to a federation root of this cell.
     *
     * @since 1.0.0
     */
    Chain,

    /**
     * The bundle has no certificate, too many, or one that cannot be read.
     *
     * @since 1.0.0
     */
    Unreadable,

    /**
     * The sequence of the bundle is not higher than that of the bundle this cell holds, although it is another one.
     *
     * @since 1.0.0
     */
    Outdated,
}
