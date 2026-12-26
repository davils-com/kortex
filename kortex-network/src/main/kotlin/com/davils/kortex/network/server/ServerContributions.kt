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

import com.davils.kaddon.core.extension.ExtensionPoint
import com.davils.kaddon.core.extension.extensionPoint

/**
 * The extension point through which addons bring the routes the listeners of [Server] serve. [Server] declares it, so
 * an addon that extends it requires [Server].
 *
 * @since 1.0.0
 */
public val Routes: ExtensionPoint<RouteContribution> =
    extensionPoint(name = "kortex.server.routes")

/**
 * The authorizers of the calls on the mesh listener; a call proceeds only when every one allows its caller, and every
 * call proceeds when none is contributed.
 *
 * @since 1.0.0
 */
public val MeshAuthorizers: ExtensionPoint<MeshAuthorizer> =
    extensionPoint(name = "kortex.server.mesh-authorizers")

/**
 * The guards of the operations on the mesh listener; a call proceeds only when every one allows its caller to call
 * its operation, and every call proceeds when none is contributed.
 *
 * @since 1.0.0
 */
public val OperationGuards: ExtensionPoint<OperationGuard> =
    extensionPoint(name = "kortex.server.operation-guards")

/**
 * The authorizers of the credentials calls present, one for each security scheme of the OpenAPI documents a service
 * serves, such as the access tokens of its users. A scheme nobody contributes an authorizer for denies every call, and
 * two addons that contribute one for the same scheme are refused when the service starts.
 *
 * On the mesh and the IPC listener they run after the peer was identified and the [MeshAuthorizers] and
 * [OperationGuards] let it in, so that a credential never replaces the access policy of the peer; [currentPeer] tells
 * the peer apart from the caller the authorizer grants.
 *
 * ```kotlin
 * extend(CallAuthorizers, AuthorizerContribution(scheme = "user", authorizer = tokens))
 * ```
 *
 * @since 1.0.0
 */
public val CallAuthorizers: ExtensionPoint<AuthorizerContribution> =
    extensionPoint(name = "kortex.server.call-authorizers") { key { contribution -> contribution.scheme } }
