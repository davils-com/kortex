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

package com.davils.kortex.addon.authservice

import com.davils.krypt.core.SecretText

/**
 * A message of the addon [Auth] to one user, which a [MessageSender] delivers.
 *
 * Immutable and thread-safe.
 *
 * @property kind why the user gets it.
 * @property tenant the short name of the tenant of the user.
 * @property tenantName the name of the tenant for people.
 * @property recipient the address of the user.
 * @property token what the user hands back to prove that the message reached them, or `null` for a kind without one. It
 * is as good as a password until it is used or expires: it belongs into the message and nowhere else, never into a log.
 * @since 1.0.0
 */
public class AuthMessage internal constructor(
    public val kind: MessageKind,
    public val tenant: String,
    public val tenantName: String,
    public val recipient: String,
    public val token: SecretText?,
) {
    /**
     * Shows the kind and the tenant, never the recipient or the token.
     *
     * @return the message as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthMessage($kind, tenant=$tenant)"
}
