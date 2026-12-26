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

package com.davils.kortex.addon.authservice.internal.configuration

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.AuthBuilder
import com.davils.kortex.addon.authservice.AuthMailModel
import com.davils.kortex.addon.authservice.AuthModel
import com.davils.kortex.addon.authservice.MailEncryption
import com.davils.kortex.addon.authservice.internal.running.Mailing
import com.davils.kortex.addon.authservice.internal.secret.SecretTokens
import com.davils.kortex.core.configuration.KeyRingRotation
import com.davils.kortex.core.configuration.Preparing
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.krypt.core.SecretText
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import kotlin.time.Duration

internal suspend fun Preparing<AuthBuilder>.described(model: AuthModel) {
    val keys = ring(name = model.keysFile, interval = model.rotationInterval, at = "/keysFile")
    val index = ring(name = model.indexFile, interval = model.rotationInterval, at = "/indexFile")
    val mailing = model.mail?.let { mail -> mailing(mail, model.rotationInterval) }
    val codes = model.administration.owners.mapNotNull { (tenant, file) ->
        ownerCode(tenant, file)?.let { code -> tenant to code }
    }
    val crypto = materials.crypto
    configure {
        take(model, mailing)
        this.crypto = crypto
        this.keys = keys
        this.index = index
        ownerCodes = codes.toMap()
    }
}

private suspend fun Preparing<AuthBuilder>.ownerCode(tenant: String, file: String): SecretText? {
    val read = materials.secret(file)
    val code = read.getOrNull()?.takeIf { found -> found.length == SecretTokens.LENGTH }
    val failure = read.failureOrNull() ?: MaterialFailure.Malformed.takeIf { code == null }
    failure?.let { found -> problem(at = "/administration/owners/$tenant", failure = found) }
    return code
}

private suspend fun Preparing<AuthBuilder>.ring(name: String, interval: Duration, at: String): KeyRingRotation {
    val rotation = KeyRingRotation(materials = materials, name = name, interval = interval)
    val unreadable = rotation.load().failureOrNull()
    unreadable?.let { failure -> problem(at = at, failure = failure) }
    return rotation
}

private suspend fun Preparing<AuthBuilder>.mailing(model: AuthMailModel, interval: Duration): Mailing {
    val unreadable = model.passwordFile?.let { file -> materials.secret(file).failureOrNull() }
    unreadable?.let { failure -> problem(at = "/mail/passwordFile", failure = failure) }
    return Mailing(
        model = model,
        tls = contextOf(model),
        rotation = TlsRotation(materials = materials, material = model.tls, interval = interval),
        materials = materials,
    )
}

private suspend fun Preparing<AuthBuilder>.contextOf(model: AuthMailModel): TlsContext? {
    if (model.encryption == MailEncryption.Off) return null
    return context(role = TlsRole.Client, material = model.tls, at = "/mail/tls")
}
