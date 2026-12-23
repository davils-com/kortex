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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.network.server.internal.listener

import com.davils.kapi.runtime.server.PeerAttributes
import com.davils.kapi.runtime.server.request.PeerIdentity
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.Principal
import com.davils.kore.core.principal.PrincipalKind
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.network.server.PeerCertificate
import com.davils.krypt.spiffe.x509.X509SvidRules
import com.davils.krypt.x509.Certificate
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.call
import io.ktor.util.Attributes
import io.ktor.util.pipeline.PipelineContext

internal const val IPC_PRINCIPAL_PREFIX: String = "ipc:"

internal fun Application.identify() {
    intercept(ApplicationCallPipeline.Call) { proceedAs(context = this, caller = callerOf(call.attributes)) }
}

internal fun callerOf(attributes: Attributes): Principal? {
    val certificate = attributes.getOrNull(PeerAttributes.certificates)?.firstOrNull()
    val identity = attributes.getOrNull(PeerAttributes.identity)
    return certificate?.let(::serviceOf) ?: identity?.let(::userOf)
}

private suspend fun proceedAs(context: PipelineContext<Unit, PipelineCall>, caller: Principal?) {
    if (caller == null) return context.proceed()
    withPrincipal(caller) { context.proceed() }
}

private fun serviceOf(certificate: Certificate): Principal? {
    val id = X509SvidRules.leaf(certificate).getOrNull() ?: return null
    val serial = certificate.serialNumber.toString()
    return principalOf(id = id.text, kind = PrincipalKind.Service, serial = serial)
}

private fun userOf(identity: PeerIdentity): Principal? =
    principalOf(id = IPC_PRINCIPAL_PREFIX + identity.user, kind = PrincipalKind.User)

private fun principalOf(id: String, kind: PrincipalKind, serial: String? = null): Principal? = isolated {
    principal(id) {
        this.kind = kind
        serial?.let { number -> attribute(name = PeerCertificate.SERIAL, value = number, sensitive = false) }
    }
}.getOrNull()
