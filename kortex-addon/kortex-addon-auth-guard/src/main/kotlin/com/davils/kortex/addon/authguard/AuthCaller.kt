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

package com.davils.kortex.addon.authguard

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableSet
import kotlin.time.Instant

/**
 * Who a call acts for, as the token of the call tells it: a user of a tenant, or a service of its own.
 *
 * Immutable and thread-safe. [toString] names nobody, because a subject is personal data.
 *
 * @property subject the id of the account of a user, or the id of the client or the agent that acts for itself.
 * @property tenant the name of the tenant; nothing of another tenant belongs to the caller.
 * @property isUser whether a person signed in, rather than a service with a token of its own.
 * @property client the application the user signed in to, or the service itself.
 * @param grantedScopes what the application may do for its user, written as `scopes`.
 * @param passedAgents the agents the call came through, written as `agents`.
 * @property session the id of the session of the user, or null for a service and for an application that goes on
 * without its user.
 * @property assurance how strongly the user proved who they are, or null for a service.
 * @property authenticatedAt when the user did that last, or null for a service.
 * @since 1.0.0
 */
public class AuthCaller internal constructor(
    public val subject: String,
    public val tenant: String,
    public val isUser: Boolean,
    public val client: String,
    grantedScopes: Set<String>,
    passedAgents: List<String>,
    public val session: String?,
    public val assurance: Assurance?,
    public val authenticatedAt: Instant?,
) {
    /**
     * What the application may do for its user; see [AuthGuard] for what a scope covers.
     *
     * @since 1.0.0
     */
    public val scopes: Set<String> = grantedScopes.immutableSet()

    /**
     * The SPIFFE ids of the agents the call came through, the last one first; empty for a call of the application.
     *
     * @since 1.0.0
     */
    public val agents: List<String> = passedAgents.immutableList()

    /**
     * Shows the tenant and whether the caller is a user, never who it is.
     *
     * @return the caller as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthCaller($tenant, isUser=$isUser)"
}
