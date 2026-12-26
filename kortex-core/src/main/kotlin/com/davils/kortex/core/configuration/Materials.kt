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

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.onSuccess
import com.davils.krypt.core.SecretText
import com.davils.krypt.keystore.Identity
import com.davils.krypt.keystore.KeystoreLimits
import com.davils.krypt.keystore.material.IdentitySpec
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.keystore.material.MaterialLoader
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import com.davils.krypt.keystore.material.MaterialSource
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor
import kotlinx.io.bytestring.ByteString

private const val MAXIMUM_NAME: Int = 4_096

/**
 * Loads the key material a configuration names through the [MaterialSource] of the application.
 *
 * Kortex never opens a file: every name goes to [source] as it was written, bounded by [limits], and nothing is
 * cached, so loading again picks up rotated material. A name that is blank or longer than 4,096 characters names no
 * material and is answered with [MaterialFailure.Missing]. A password of a key is revealed only while the key is
 * decoded and destroyed afterwards.
 *
 * Safe to share between coroutines.
 *
 * @property crypto the primitives that decode the material and back the TLS contexts built from it.
 * @param source where the material lies; foreign code, whose failures krypt contains.
 * @param limits the limits of reading one piece of material.
 * @param secrets where the texts of [secret] lie, [source] by default; foreign code as well. The one of `launch`
 * refuses every text that others than its owner may read.
 * @property directory the directory of the host the material lies in, or `null` if it lies in none, so that no addon
 * hands it out a second time.
 * @since 1.0.0
 */
public class Materials(
    public val crypto: Crypto,
    source: MaterialSource,
    limits: KeystoreLimits = KeystoreLimits.Default,
    private val secrets: MaterialSource = source,
    @property:DavilsInternal public val directory: String? = null,
) {
    private val loader: MaterialLoader = MaterialLoader(crypto = crypto, source = source, limits = limits)

    /**
     * Loads the identity [material] names and proves that its key and its certificate belong together.
     *
     * @param material where the identity lies.
     * @return the identity, or why it could not be loaded.
     * @since 1.0.0
     */
    public suspend fun identity(material: IdentityMaterial): Outcome<Identity, MaterialFailure> {
        val certificates = refOf(material.certificates)
        val key = refOf(material.key)
        if (certificates == null || key == null) return Outcome.Failure(MaterialFailure.Missing)
        val password = material.password?.let { secret -> SecretText.of(secret.reveal()) }
        val spec = IdentitySpec.PemBundle(certificates = certificates, key = key, password = password)
        val loaded = loader.identity(spec)
        password?.destroy()
        return loaded
    }

    /**
     * Loads the trust anchors of the certificates [names] name, in their order.
     *
     * @param names the names of the certificates.
     * @return the anchors, or why one of them could not be loaded.
     * @since 1.0.0
     */
    public suspend fun anchors(names: List<String>): Outcome<List<TrustAnchor>, MaterialFailure> {
        val loaded = mutableListOf<TrustAnchor>()
        var failure: MaterialFailure? = null
        val pending = names.iterator()
        while (failure == null && pending.hasNext()) {
            val outcome = anchorsOf(pending.next())
            outcome.onSuccess { anchors -> loaded += anchors }
            failure = outcome.failureOrNull()
        }
        return failure?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(loaded.toList())
    }

    /**
     * Loads the certificates [names] name, in their order: every CERTIFICATE block of a PEM text or one certificate in
     * DER.
     *
     * @param names the names of the certificates.
     * @return the certificates, or why one of them could not be loaded.
     * @since 1.0.0
     */
    public suspend fun certificates(names: List<String>): Outcome<List<Certificate>, MaterialFailure> {
        val loaded = mutableListOf<Certificate>()
        var failure: MaterialFailure? = null
        val pending = names.iterator()
        while (failure == null && pending.hasNext()) {
            val outcome = certificatesOf(pending.next())
            outcome.onSuccess { certificates -> loaded += certificates }
            failure = outcome.failureOrNull()
        }
        return failure?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(loaded.toList())
    }

    /**
     * Reads the secret text [name] names, such as a password an operator or a vault agent replaces while the service
     * runs: UTF-8, without the line break at its end, at most [MAX_SECRET_BYTES] bytes. The caller destroys it.
     *
     * @param name the name of the text.
     * @return the secret, or why it could not be read; an empty text is [MaterialFailure.Malformed].
     * @since 1.0.0
     */
    public suspend fun secret(name: String): Outcome<SecretText, MaterialFailure> {
        val ref = refOf(name) ?: return Outcome.Failure(MaterialFailure.Missing)
        val read = attempted { secrets.read(ref, MAX_SECRET_BYTES) }
        return when (val found = read.getOrDefault(MaterialRead.Unavailable)) {
            is MaterialRead.Found -> secretOf(found.bytes)
            MaterialRead.Missing -> Outcome.Failure(MaterialFailure.Missing)
            MaterialRead.Unavailable -> Outcome.Failure(MaterialFailure.Unavailable)
        }
    }

    /**
     * Shows the crypto, never the material.
     *
     * @return the materials as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Materials($loader)"

    private suspend fun anchorsOf(name: String): Outcome<List<TrustAnchor>, MaterialFailure> {
        val ref = refOf(name) ?: return Outcome.Failure(MaterialFailure.Missing)
        return loader.anchors(ref)
    }

    private suspend fun certificatesOf(name: String): Outcome<List<Certificate>, MaterialFailure> {
        val ref = refOf(name) ?: return Outcome.Failure(MaterialFailure.Missing)
        return loader.certificates(ref)
    }

    private fun secretOf(bytes: ByteString): Outcome<SecretText, MaterialFailure> {
        val isFitting = bytes.size <= MAX_SECRET_BYTES
        val decoded = isolated { bytes.toByteArray().decodeToString(throwOnInvalidSequence = true) }
        val text = decoded.getOrDefault("").removeSuffix("\n")
        val trimmed = text.removeSuffix("\r")
        val isUsable = isFitting && trimmed.isNotEmpty()
        if (!isUsable) return Outcome.Failure(MaterialFailure.Malformed)
        return Outcome.Success(SecretText.of(trimmed))
    }

    private fun refOf(name: String): MaterialRef? {
        val isNamed = name.isNotBlank() && name.length <= MAXIMUM_NAME
        if (!isNamed) return null
        return MaterialRef(name)
    }

    /**
     * The limits of the materials.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most bytes a secret text may have.
         *
         * @since 1.0.0
         */
        public const val MAX_SECRET_BYTES: Int = 65_536
    }
}
