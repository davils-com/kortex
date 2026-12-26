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
import com.davils.kortex.network.server.internal.listener.PeerElement
import kotlinx.coroutines.currentCoroutineContext

/**
 * Returns the peer that connected to the listener which serves the current call: the service of the certificate on the
 * mesh listener and `ipc:<user>` on the IPC listener.
 *
 * It names who sent the call, whatever credential the call carries. `currentPrincipal()` of Kore names whom the call
 * acts for: the caller an [Authorizer][com.davils.kapi.runtime.server.security.Authorizer] of [CallAuthorizers] granted
 * when the operation demands a credential, and this peer when it does not.
 *
 * @return the peer, or `null` outside of a call and on a listener that identifies no peer.
 * @since 1.0.0
 */
public suspend fun currentPeer(): Principal? = currentCoroutineContext()[PeerElement]?.peer
