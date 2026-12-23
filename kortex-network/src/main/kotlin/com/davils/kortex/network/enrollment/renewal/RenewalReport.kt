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

package com.davils.kortex.network.enrollment.renewal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.enrollment.EnrollmentFailure
import kotlin.time.Duration

/**
 * Learns how the attempts of a [Renewal] end, for the modules of Kortex that renew a certificate.
 *
 * @since 1.0.0
 */
@DavilsInternal
public interface RenewalReport {
    /**
     * The certificate was renewed.
     *
     * @param validity the validity of the new certificate.
     * @since 1.0.0
     */
    public fun renewed(validity: Validity)

    /**
     * An attempt failed; another follows.
     *
     * @param failure why.
     * @param attempt how far the pauses have grown.
     * @param remaining the time the current certificate has left, negative once it expired.
     * @since 1.0.0
     */
    public fun failed(failure: EnrollmentFailure, attempt: Int, remaining: Duration)

    /**
     * The current certificate expired before it was renewed; told once.
     *
     * @param validity the validity of the expired certificate.
     * @since 1.0.0
     */
    public fun expired(validity: Validity)
}
