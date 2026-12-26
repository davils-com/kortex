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

/**
 * A way an [OAuthClient] gets tokens.
 *
 * @property reference the value of the parameter `grant_type`.
 * @since 1.0.0
 */
public enum class GrantKind(public val reference: String) {
    /**
     * A user signs in and lets the client act for them.
     *
     * @since 1.0.0
     */
    AuthorizationCode("authorization_code"),

    /**
     * The client gets a new token for a user without asking them again.
     *
     * @since 1.0.0
     */
    RefreshToken("refresh_token"),

    /**
     * The client acts for itself, without a user.
     *
     * @since 1.0.0
     */
    ClientCredentials("client_credentials"),

    /**
     * An agent that got the token of a user exchanges it for one it can call another agent with.
     *
     * @since 1.0.0
     */
    TokenExchange("urn:ietf:params:oauth:grant-type:token-exchange"),
}
