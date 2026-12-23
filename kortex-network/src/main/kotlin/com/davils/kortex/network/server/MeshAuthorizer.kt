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

package com.davils.kortex.network.server

import com.davils.kore.core.principal.Principal

/**
 * Decides whether a peer of the mesh may call this service, after mutual TLS proved its SPIFFE id. An addon
 * contributes it to [MeshAuthorizers]; once one is contributed, the mesh listener answers every call with 403 that
 * not every authorizer allows, such as the access policies of the control plane.
 *
 * Foreign code: a call of it runs contained, and a failure of it denies the call.
 *
 * @since 1.0.0
 */
public fun interface MeshAuthorizer {
    /**
     * Decides whether [caller] may call this service.
     *
     * @param caller the peer, by the SPIFFE id of its certificate.
     * @return whether the call may proceed.
     * @since 1.0.0
     */
    public suspend fun allows(caller: Principal): Boolean
}
