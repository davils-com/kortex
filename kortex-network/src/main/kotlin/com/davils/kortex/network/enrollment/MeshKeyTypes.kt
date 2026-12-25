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
import com.davils.krypt.core.algorithm.KeyType

/**
 * The types of keys a certificate of the mesh may have, for the modules of Kortex that make such keys: those the TLS
 * of the JDK has a signature scheme for. A key that only agrees on secrets, such as ML-KEM, signs no request, and a
 * certificate for a key such as ML-DSA is issued, but no handshake succeeds with it. RSA starts at 3072 bits, because
 * the crypto policy of krypt makes no shorter key.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object MeshKeyTypes {
    /**
     * The allowed types.
     *
     * @since 1.0.0
     */
    public val allowed: Set<KeyType> = setOf(
        KeyType.P256,
        KeyType.P384,
        KeyType.P521,
        KeyType.Ed25519,
        KeyType.Ed448,
        KeyType.Rsa3072,
        KeyType.Rsa4096,
    )

    /**
     * What a refusal of any other type says, with the allowed ones.
     *
     * @since 1.0.0
     */
    public val message: String =
        "must be a type of key TLS works with: ${allowed.joinToString { type -> type.name }}"
}
