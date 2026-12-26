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

package com.davils.kortex.network.enrollment

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kortex.network.server.internal.tls.Handshake
import com.davils.krypt.tls.TlsContext

/**
 * Tries a TLS handshake between two contexts in memory, for the modules of Kortex that put a new certificate into use:
 * one that no handshake succeeds with must not replace the one in use.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object MeshHandshake {
    /**
     * Tells whether [client] and [server] agree and accept each other. It blocks for the few computations of a
     * handshake and reaches no network.
     *
     * @param client the context that connects.
     * @param server the context that accepts.
     * @return `true` when both sides completed the handshake.
     * @since 1.0.0
     */
    public fun succeeds(client: TlsContext, server: TlsContext): Boolean {
        val tried = isolated { Handshake(client = client.createEngine(), server = server.createEngine()).succeeds() }
        return tried.getOrDefault(false)
    }
}
