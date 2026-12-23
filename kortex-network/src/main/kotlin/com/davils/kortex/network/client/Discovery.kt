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

package com.davils.kortex.network.client

/**
 * Where the instances of the services a service calls are, such as the endpoints the control plane lists or the
 * static endpoints of [ClientsBuilder.target].
 *
 * Every call asks the discovery once, so an implementation answers from memory, such as from a cache it keeps up to
 * date by watching, and never blocks. Implementations are thread-safe.
 *
 * @since 1.0.0
 */
public fun interface Discovery {
    /**
     * The zone the calling service runs in, so that calls prefer the instances of its zone; `null` when unknown,
     * and then no zone is preferred.
     *
     * @since 1.0.0
     */
    public val zone: String? get() = null

    /**
     * The cell the calling service runs in, so that calls prefer the instances of its cell; `null` when unknown, and
     * then every instance counts as being in it.
     *
     * @since 1.0.0
     */
    public val cell: String? get() = null

    /**
     * The region the calling service runs in, so that calls stay in it; `null` when unknown, and then every instance
     * counts as being in it.
     *
     * @since 1.0.0
     */
    public val region: String? get() = null

    /**
     * Returns the endpoints of the ready instances of [service].
     *
     * @param service the name of the service.
     * @return the endpoints; empty when no instance is ready or the service is unknown.
     * @since 1.0.0
     */
    public suspend fun endpoints(service: String): List<Endpoint>
}
