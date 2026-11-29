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

package com.davils.kortex.agent

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the [Agent] of a service.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AgentBuilder internal constructor() : ValidatingBuilder<AgentConfiguration>() {
    override val subject: String get() = "agent"

    /**
     * The primitives of krypt, with which the agent makes the key of every renewed certificate.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var crypto: Crypto? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The credentials of the service, whose contexts the mesh listener and the clients use; the agent renews them.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var credentials: MeshCredentials? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The discovery the clients of the service use, which the agent fills from the endpoint slices; null when the
     * service calls no other service of the mesh.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var discovery: MeshDiscovery? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The host name or IP address under which the other services reach the mesh listener of this instance.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var host: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the host this instance runs on, such as the name of its node; with it, the instance advertises its
     * IPC listener to the instances of the same host, and those of other services on the same host are found over
     * IPC, when their listener has a named address or a pipe; one on a socket path is found on the mesh. Null keeps
     * every call on the mesh.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var hostId: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The target of the clients that reaches the control plane; [DEFAULT_CONTROL_PLANE] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var controlPlane: String = DEFAULT_CONTROL_PLANE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The target of the clients that reaches the authority; [DEFAULT_AUTHORITY] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var authority: String = DEFAULT_AUTHORITY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the agent tells the control plane that the instance lives, and how long it waits before it lists again
     * after a watch ended; between [MIN_HEARTBEAT] and [MAX_HEARTBEAT], and shorter than [instanceTtl].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var heartbeat: Duration = DEFAULT_HEARTBEAT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the control plane keeps the instance after its last heartbeat; whole seconds between [MIN_INSTANCE_TTL]
     * and [MAX_INSTANCE_TTL].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var instanceTtl: Duration = DEFAULT_INSTANCE_TTL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the mesh listener lets only the callers through that the access policies allow; true by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isAccessEnforced: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The type of the key of every renewed certificate; [KeyType.P256] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var keyType: KeyType = KeyType.P256
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): AgentConfiguration = AgentConfiguration(
        crypto = crypto,
        credentials = credentials,
        discovery = discovery,
        host = host,
        hostId = hostId,
        controlPlane = controlPlane,
        authority = authority,
        heartbeat = heartbeat,
        instanceTtl = instanceTtl,
        isAccessEnforced = isAccessEnforced,
        keyType = keyType,
    )

    /**
     * The defaults and limits of the agent.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The target of the control plane, unless another one is named.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_CONTROL_PLANE: String = "control-plane"

        /**
         * The target of the authority, unless another one is named.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_AUTHORITY: String = "authority"

        /**
         * The interval of the heartbeats, unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_HEARTBEAT: Duration = 3.seconds

        /**
         * The shortest interval of the heartbeats.
         *
         * @since 1.0.0
         */
        public val MIN_HEARTBEAT: Duration = 100.milliseconds

        /**
         * The longest interval of the heartbeats.
         *
         * @since 1.0.0
         */
        public val MAX_HEARTBEAT: Duration = 1.minutes

        /**
         * How long the control plane keeps an instance without heartbeat, unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_INSTANCE_TTL: Duration = 10.seconds

        /**
         * The shortest time an instance may be kept without heartbeat.
         *
         * @since 1.0.0
         */
        public val MIN_INSTANCE_TTL: Duration = 1.seconds

        /**
         * The longest time an instance may be kept without heartbeat.
         *
         * @since 1.0.0
         */
        public val MAX_INSTANCE_TTL: Duration = 5.minutes
    }
}
