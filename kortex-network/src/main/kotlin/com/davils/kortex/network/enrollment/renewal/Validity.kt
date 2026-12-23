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
import com.davils.krypt.x509.Certificate
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * From when until when a certificate of a service is valid, for the modules of Kortex that renew one.
 *
 * @property notBefore the first moment.
 * @property notAfter the last moment.
 * @since 1.0.0
 */
@DavilsInternal
public class Validity(public val notBefore: Instant, public val notAfter: Instant) {
    /**
     * How long the certificate is valid in all.
     *
     * @since 1.0.0
     */
    public val lifetime: Duration get() = notAfter - notBefore

    /**
     * Reads the validity of a certificate.
     *
     * @param certificate the certificate.
     * @since 1.0.0
     */
    public constructor(certificate: Certificate) : this(
        notBefore = certificate.notBefore,
        notAfter = certificate.notAfter,
    )

    override fun toString(): String = "Validity($notBefore, $notAfter)"
}
