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

package com.davils.kortex.network.enrollment

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.krypt.keystore.Identity
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate

/**
 * What a service holds once the authority issued it a certificate: its key with the certificate and its chain, the
 * SPIFFE id the certificate names and the authorities the mesh trusts.
 *
 * Its `toString` never shows the key. Only the modules of Kortex make one.
 *
 * @property identity the key and the certificate, for the TLS contexts of the service.
 * @property subject the SPIFFE id of the service.
 * @property anchors the authorities the mesh trusts.
 * @property sequence the version of [anchors], as the authority numbered them.
 * @since 1.0.0
 */
public class Enrolled @DavilsInternal constructor(
    public val identity: Identity,
    public val subject: SpiffeId,
    public val anchors: List<Certificate>,
    public val sequence: Long,
) {
    override fun toString(): String = "Enrolled($subject, until=${identity.certificate.notAfter})"
}
