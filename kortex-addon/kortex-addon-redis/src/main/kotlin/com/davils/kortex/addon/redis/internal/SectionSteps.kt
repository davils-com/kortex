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

package com.davils.kortex.addon.redis.internal

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.redis.RedisBuilder
import com.davils.kortex.addon.redis.RedisCredentialsModel
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.core.configuration.Preparing
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.krypt.tls.NamedGroup
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole

private const val TLS: String = "/tls"
private const val LOGIN: String = "/credentials/passwordFile"
private const val SENTINELS: String = "/sentinelCredentials/passwordFile"
private val classic: List<NamedGroup> = listOf(
    NamedGroup.X25519MlKem768,
    NamedGroup.SecP256r1MlKem768,
    NamedGroup.X25519,
    NamedGroup.Secp256r1,
    NamedGroup.Secp384r1,
)

internal suspend fun Preparing<RedisBuilder>.described(model: RedisModel) {
    val tls = contextOf(model)
    val service = model.credentials?.let { login -> provided(login, LOGIN) }
    val watching = model.sentinelCredentials?.let { login -> provided(login, SENTINELS) }
    val rotation = TlsRotation(materials = materials, material = model.tls, interval = model.rotationInterval)
    configure {
        isConnectedOnStart = model.isConnectedOnStart
        drainTimeout = model.drainTimeout
        isDiagnosed = model.isDiagnosed
        this.rotation = rotation.takeIf { tls != null }
        connected(model = model, credentials = service, tls = tls)
        spread(model = model, credentials = watching, tls = tls)
        parts(model)
    }
}

private suspend fun Preparing<RedisBuilder>.contextOf(model: RedisModel): TlsContext? {
    if (model.isPlaintext) return null
    return context(role = TlsRole.Client, material = model.tls, at = TLS) {
        if (model.isClassicAllowed) namedGroups = classic
    }
}

private suspend fun Preparing<RedisBuilder>.provided(model: RedisCredentialsModel, at: String): CredentialsProvider? {
    val file = model.passwordFile
    if (file == null) {
        val fixed = model.password?.let { password -> Credentials(model.user, secretText(password)) }
        return fixed?.let(CredentialsProvider::of)
    }
    val unreadable = materials.secret(file).failureOrNull()
    unreadable?.let { failure -> problem(at = at, failure = failure) }
    return FileCredentials(user = model.user, file = file, materials = materials)
}
