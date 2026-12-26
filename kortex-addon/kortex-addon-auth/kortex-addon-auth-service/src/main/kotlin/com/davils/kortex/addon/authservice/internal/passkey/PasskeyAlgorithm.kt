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

package com.davils.kortex.addon.authservice.internal.passkey

import com.davils.krypt.core.algorithm.SignatureAlgorithm

private const val X: Long = -2
private const val Y: Long = -3
private const val MODULUS: Long = -1
private const val EXPONENT: Long = -2

internal enum class PasskeyAlgorithm(
    val id: Long,
    val type: Long,
    val curve: Long?,
    val signature: SignatureAlgorithm,
    val fixed: Map<String, String>,
    val parameters: Map<String, Long>,
) {
    Es256(
        id = -7,
        type = 2,
        curve = 1,
        signature = SignatureAlgorithm.EcdsaSha256,
        fixed = mapOf("kty" to "EC", "crv" to "P-256"),
        parameters = mapOf("x" to X, "y" to Y),
    ),
    Ed25519(
        id = -8,
        type = 1,
        curve = 6,
        signature = SignatureAlgorithm.Ed25519,
        fixed = mapOf("kty" to "OKP", "crv" to "Ed25519"),
        parameters = mapOf("x" to X),
    ),
    Rs256(
        id = -257,
        type = 3,
        curve = null,
        signature = SignatureAlgorithm.RsaPkcs1Sha256,
        fixed = mapOf("kty" to "RSA"),
        parameters = mapOf("n" to MODULUS, "e" to EXPONENT),
    ),
}
