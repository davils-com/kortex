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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.principal.Principal
import com.davils.kore.core.principal.principal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal object Sitting {
    private const val SESSION: String = "session"
    private const val ASSURANCE: String = "assurance"
    private const val METHODS: String = "methods"
    private const val AUTHENTICATED: String = "authenticatedAt"
    private const val EXPIRES: String = "expiresAt"
    private const val SEPARATOR: String = " "

    fun of(session: Session, tenant: Tenant): Principal = principal("${session.account}") {
        this.tenant = tenant.slug
        attribute(name = SESSION, value = "${session.id}")
        attribute(name = ASSURANCE, value = session.assurance.reference)
        attribute(name = METHODS, value = session.methods.joinToString(SEPARATOR, transform = Method::reference))
        attribute(name = AUTHENTICATED, value = "${session.authenticatedAt}")
        attribute(name = EXPIRES, value = "${session.expiresAt}")
    }

    fun sessionOf(principal: Principal): Session {
        val told = { name: String -> checkNotNull(principal.attributes[name]) { "The caller has no session" } }
        val methods = told(METHODS).split(SEPARATOR)
        return Session(
            id = Uuid.parse(told(SESSION)),
            account = Uuid.parse(principal.id),
            assurance = checkNotNull(Assurance.of(told(ASSURANCE))),
            methods = methods.map(Method::of).toSet(),
            authenticatedAt = Instant.parse(told(AUTHENTICATED)),
            expiresAt = Instant.parse(told(EXPIRES)),
        )
    }
}
