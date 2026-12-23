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

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "authority"
private const val CERTIFICATE: String = "/certificate"
private const val ANCHORS: String = "/anchors"
private const val INTERMEDIATES: String = "/intermediates"

/**
 * The section `authority` of the configuration of a service, which configures [Authority] from an [AuthorityModel].
 *
 * ```kotlin
 * val issuing = AuthoritySection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Authority, issuing) { signer = hsm }
 * }
 * ```
 *
 * The preparation loads the certificate of the authority, its anchors and its intermediates through the materials
 * of the application and sets the primitives of the materials; every missing or broken certificate is reported at
 * once. The signer is never part of a configuration: the caller of `install` sets it, and may set other primitives.
 *
 * @since 1.0.0
 */
public val AuthoritySection: Section<AuthorityModel, AuthorityBuilder> =
    section(configuration<AuthorityModel>(SECTION) { validated() }) { model ->
        val own = certificates(listOf(model.certificate), at = CERTIFICATE).firstOrNull()
        val trusted = certificates(model.anchors, at = ANCHORS)
        val between = certificates(model.intermediates, at = INTERMEDIATES)
        val primitives = materials.crypto
        configure {
            crypto = primitives
            trustDomain = model.trustDomain
            certificate = own
            anchors = trusted
            intermediates = between
            validity = model.validity
            tokenTtl = model.tokenTtl
            crlInterval = model.crlInterval
            crlValidity = model.crlValidity
            leadership = model.leadership
            bundleSequence = model.bundleSequence
            model.admins.forEach { id -> admin(id) }
        }
    }
