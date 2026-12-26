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

package com.davils.kortex.network.server

import com.davils.kapi.runtime.server.security.Authorizer
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableSet

/**
 * The authorizer an addon contributes under [CallAuthorizers] for one security scheme of the OpenAPI documents a
 * service serves.
 *
 * @property scheme the name of the scheme in `components.securitySchemes` of the documents.
 * @property authorizer decides about the credentials of the scheme; foreign code that runs contained, whose failure
 * denies the call.
 * @param exposures the kinds of listener that ask [authorizer]; on any other the scheme denies every call. Never empty.
 * @throws IllegalArgumentException when [scheme] is blank or [exposures] is empty.
 * @since 1.0.0
 */
public class AuthorizerContribution(
    public val scheme: String,
    public val authorizer: Authorizer,
    exposures: Set<Exposure> = setOf(Exposure.Public, Exposure.Mesh, Exposure.Ipc),
) {
    /**
     * The kinds of listener that ask [authorizer].
     *
     * @since 1.0.0
     */
    public val exposures: Set<Exposure> = exposures.immutableSet()

    init {
        require(scheme.isNotBlank()) { "The name of a security scheme is not blank" }
        require(this.exposures.isNotEmpty()) { "An authorizer serves at least one kind of listener" }
    }

    /**
     * Shows the scheme and the listeners, never the authorizer.
     *
     * @return the contribution as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthorizerContribution($scheme, ${exposures.sorted()})"
}
