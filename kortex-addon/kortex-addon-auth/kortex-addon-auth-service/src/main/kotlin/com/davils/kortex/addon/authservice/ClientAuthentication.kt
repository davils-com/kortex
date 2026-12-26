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
 * How an [OAuthClient] proves who it is when it asks for tokens.
 *
 * @since 1.0.0
 */
public enum class ClientAuthentication {
    /**
     * Not at all, because it cannot keep a secret: an app on a device or in a browser. PKCE protects its codes.
     *
     * @since 1.0.0
     */
    None,

    /**
     * With a secret the service issued, over HTTP Basic or in the form.
     *
     * @since 1.0.0
     */
    Secret,

    /**
     * With a statement it signs with its own key, as RFC 7523 describes it; the service only knows the public key.
     * RFC 10070 lets the statement name one audience only, the issuer of the tenant, never the address of an endpoint.
     *
     * @since 1.0.0
     */
    Key,

    /**
     * With its certificate in the mesh, so an agent needs no secret of its own.
     *
     * @since 1.0.0
     */
    Peer,
}
