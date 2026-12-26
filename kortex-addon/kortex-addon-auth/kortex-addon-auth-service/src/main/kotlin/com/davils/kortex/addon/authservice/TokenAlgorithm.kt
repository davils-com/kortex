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

package com.davils.kortex.addon.authservice

import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.jose.jws.JwsAlgorithm

/**
 * How the tokens of a tenant are signed.
 *
 * @since 1.0.0
 */
public enum class TokenAlgorithm(internal val type: KeyType, internal val signature: JwsAlgorithm) {
    /**
     * ECDSA with P-384 and SHA-384.
     *
     * @since 1.0.0
     */
    Es384(KeyType.P384, JwsAlgorithm.ES384),

    /**
     * ECDSA with P-256 and SHA-256, for clients that know nothing else.
     *
     * @since 1.0.0
     */
    Es256(KeyType.P256, JwsAlgorithm.ES256),
}
