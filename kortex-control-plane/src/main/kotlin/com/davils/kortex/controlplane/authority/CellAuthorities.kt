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

package com.davils.kortex.controlplane.authority

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.extension.BasicConstraints
import com.davils.krypt.x509.extension.NameConstraints
import com.davils.krypt.x509.name.GeneralName

/**
 * Tells whether [certificate] is the authority of one cell of a federation: an authority that may sign no other
 * authority below it, with a path length of zero, and whose name constraints permit the URI of [trustDomain] and
 * nothing else, excluding nothing.
 *
 * Shared between the modules of Kortex; not meant for consumers.
 *
 * @param certificate the certificate to check.
 * @param trustDomain the name of the trust domain of the cell.
 * @return whether the certificate is constrained to exactly that trust domain.
 * @since 1.0.0
 */
@DavilsInternal
public fun isCellAuthority(certificate: Certificate, trustDomain: String): Boolean {
    val extensions = certificate.extensions
    val isLeafSigner = extensions.basicConstraints == BasicConstraints(isCa = true, pathLength = 0)
    val isOnlyDomain = extensions.nameConstraints == NameConstraints(permitted = listOf(GeneralName.Uri(trustDomain)))
    return isLeafSigner && isOnlyDomain
}
