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
 * Decides whether a peer of the mesh may call one operation of this service, once a [MeshAuthorizer] let it in. An
 * addon contributes it to [OperationGuards]; the mesh listener asks every guard before the body of a call is read
 * and answers 403 when one refuses, such as for an access policy of the control plane that names the operations its
 * sources may call. It asks for every route, the handshake of a WebSocket channel included.
 *
 * Foreign code: a call of it runs contained, and a failure of it refuses the call.
 *
 * @since 1.0.0
 */
public fun interface OperationGuard {
    /**
     * Decides whether [caller] may call [operation].
     *
     * @param operation the name of the operation, its `operationId`, the name of the channel or
     * [RouteContribution.operation], or `null` for a route without a name, which only a caller that may call the whole
     * service may reach.
     * @param caller the peer, by the SPIFFE id of its certificate, or `null` when the listener knows none.
     * @return whether the call may proceed.
     * @since 1.0.0
     */
    public suspend fun allows(operation: String?, caller: Principal?): Boolean
}
