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

/**
 * The kind of listener an API may be served on. Every route declares its exposures, and a listener serves only the
 * routes that name its kind, so that an internal API can never reach a public listener by mistake.
 *
 * @since 1.0.0
 */
public enum class Exposure {
    /**
     * A listener on the network for callers outside the mesh, with the TLS its configuration names.
     *
     * @since 1.0.0
     */
    Public,

    /**
     * A listener on the network for the services of the mesh, with mutual TLS.
     *
     * @since 1.0.0
     */
    Mesh,

    /**
     * A listener for processes on the same host, over the IPC of Konnect.
     *
     * @since 1.0.0
     */
    Ipc,

    /**
     * The listener on which a service without a certificate enrolls with the authority.
     *
     * @since 1.0.0
     */
    Bootstrap,
}
