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

package com.davils.kortex.authority

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the authority and the enrollment report for their configuration.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A part the authority or the enrollment needs is missing.
     *
     * @since 1.0.0
     */
    public val MISSING: ViolationCode = ViolationCode("kortex.authority.missing")

    /**
     * A duration is out of its range.
     *
     * @since 1.0.0
     */
    public val OUT_OF_RANGE: ViolationCode = ViolationCode("kortex.authority.out-of-range")

    /**
     * A certificate, a key or a name does not fit what it is used for.
     *
     * @since 1.0.0
     */
    public val MISMATCH: ViolationCode = ViolationCode("kortex.authority.mismatch")

    /**
     * The certificate of a federated authority is not the intermediate its offline root signed for its trust domain
     * alone.
     *
     * @since 1.0.0
     */
    public val FEDERATION_CONSTRAINT: ViolationCode = ViolationCode("kortex.authority.federation-constraint")
}
