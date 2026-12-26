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

package com.davils.kortex.addon.postgres.internal

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.addon.postgres.PostgresBuilder
import com.davils.kortex.addon.postgres.PostgresCredentialsModel
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.core.configuration.Preparing
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.name.Identifier
import com.davils.krypt.tls.NamedGroup
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole

private const val TLS: String = "/tls"
private const val LOGIN: String = "/credentials/passwordFile"
private const val OWNER: String = "/owner/passwordFile"
private const val PROTOCOL: String = "postgresql"
private val classic: List<NamedGroup> = listOf(
    NamedGroup.X25519MlKem768,
    NamedGroup.SecP256r1MlKem768,
    NamedGroup.X25519,
    NamedGroup.Secp256r1,
    NamedGroup.Secp384r1,
)

internal suspend fun Preparing<PostgresBuilder>.described(model: PostgresModel) {
    val tls = contextOf(model)
    val service = provided(model.credentials, LOGIN)
    val owning = model.owner?.let { owner -> provided(owner, OWNER) }
    val rotation = TlsRotation(materials = materials, material = model.tls, interval = model.rotationInterval)
    configure {
        isConnectedOnStart = model.isConnectedOnStart
        drainTimeout = model.drainTimeout
        this.rotation = rotation.takeIf { tls != null }
        val grantee = Identifier.parseOrNull(model.credentials.user)
        if (owning != null && grantee != null) owner(credentials = owning, grantee = grantee)
        connected(model = model, credentials = service, tls = tls)
        observed(model.telemetry)
        pooled(model.pool)
        separated(model.tenancy)
        switched(model)
    }
}

private suspend fun Preparing<PostgresBuilder>.contextOf(model: PostgresModel): TlsContext? {
    if (model.isPlaintext) return null
    return context(role = TlsRole.Client, material = model.tls, at = TLS) {
        applicationProtocols = listOf(PROTOCOL)
        if (model.handshake.isClassicAllowed) namedGroups = classic
    }
}

private suspend fun Preparing<PostgresBuilder>.provided(
    model: PostgresCredentialsModel,
    at: String,
): CredentialsProvider {
    val file = model.passwordFile
    val fixed = model.password?.let { password -> Credentials.Password(model.user, secretText(password)) }
    if (file == null) return CredentialsProvider { fixed ?: Credentials.Certificate(model.user) }
    val unreadable = materials.secret(file).failureOrNull()
    unreadable?.let { failure -> problem(at = at, failure = failure) }
    return FileCredentials(user = model.user, file = file, materials = materials)
}

private fun PostgresBuilder.switched(model: PostgresModel) {
    if (model.migrations.mode != MigrationMode.Off) migrated(model.migrations)
    if (model.notifications.isEnabled) notified(model.notifications)
    if (model.outbox.isEnabled) relayed(model.outbox)
    if (model.exposed.isEnabled) queried(model.exposed)
    if (model.coordination.isEnabled) coordinated(model.coordination)
}
