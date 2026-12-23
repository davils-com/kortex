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

import com.davils.krypt.core.SecretText
import com.davils.krypt.spiffe.SpiffeId

/**
 * A single-use token with which a service without a certificate enrolls with the authority once, as the identity
 * the token names. The authority keeps only a digest of it; the token itself exists only here and with the service
 * it is handed to, together with the certificate of the authority.
 *
 * Its `toString` never shows the token.
 *
 * @property id the public part of the token, under which the authority finds its digest.
 * @property subject the identity the service enrolls as.
 * @property text the whole token, to hand to the service; destroy it once it was handed on.
 * @since 1.0.0
 */
public class JoinToken internal constructor(
    public val id: String,
    public val subject: SpiffeId,
    public val text: SecretText,
) {
    override fun toString(): String = "JoinToken($id, $subject)"
}
