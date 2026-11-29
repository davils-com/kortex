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

package com.davils.kortex.raft

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the member of a Raft group a service runs and the peers it talks to over the mesh or IPC.
 *
 * ```
 * install(Raft) {
 *     node {
 *         id = NodeId(1L)
 *         members = Membership(setOf(NodeId(1L), NodeId(2L), NodeId(3L)))
 *         machine = counters
 *     }
 *     peer(NodeId(2L), principal = "spiffe://prod.example/service/store-2", via = "store-2")
 *     peer(NodeId(3L), principal = "spiffe://prod.example/service/store-3", via = "store-3")
 * }
 * ```
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every call throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class RaftGroupBuilder internal constructor() : ValidatingBuilder<RaftGroupConfiguration>() {
    private val peers: MutableMap<String, RaftPeer> = linkedMapOf()
    private var node: RaftBuilder.() -> Unit = {}

    override val subject: String get() = "raft group"

    /**
     * The bytes of messages sent to a peer in one call, between 1 and [MAX_BATCH_BYTES]; [DEFAULT_BATCH_BYTES] by
     * default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var batchBytes: Long = DEFAULT_BATCH_BYTES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bytes of a snapshot sent to a peer in one call, between 1 and [MAX_CHUNK_BYTES]; [DEFAULT_CHUNK_BYTES] by
     * default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var chunkBytes: Int = DEFAULT_CHUNK_BYTES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most messages waiting for one peer; [RaftBuilder.DEFAULT_INBOX] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var outbox: Int = RaftBuilder.DEFAULT_INBOX
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a call to a peer may take before its messages are dropped, more than zero and at most [MAX_TIMEOUT];
     * [DEFAULT_TIMEOUT] by default. Raft sends what a dropped call carried again, so a peer that does not answer
     * never holds up the messages that follow.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var timeout: Duration = DEFAULT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes the member, as for [raftNode]; the plugin hands in its transport.
     *
     * @param block the member.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun node(block: RaftBuilder.() -> Unit) {
        checkOpen()
        node = block
    }

    /**
     * Names another member of the group; once per member.
     *
     * @param node the identity of the member.
     * @param principal the principal it calls as, such as its SPIFFE id.
     * @param via the target of the plugin `Clients` that reaches it.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun peer(node: NodeId, principal: String, via: String) {
        collect(
            target = peers,
            key = node.value.toString(),
            builder = PeerBuilder(node, principal, via),
            property = ::peers,
        ) { }
    }

    override fun assemble(): RaftGroupConfiguration = RaftGroupConfiguration(
        node = node,
        peers = peers.values.associateBy { peer -> peer.node.value },
        batchBytes = batchBytes,
        chunkBytes = chunkBytes,
        outbox = outbox,
        timeout = timeout,
    )

    private class PeerBuilder(private val node: NodeId, private val principal: String, private val via: String) :
        ValidatingBuilder<RaftPeer>() {
        override val subject: String get() = "peer"

        override fun assemble(): RaftPeer = RaftPeer(node = node, principal = principal, via = via)
    }

    /**
     * The defaults and limits of the group.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The bytes of a batch unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_BATCH_BYTES: Long = 2_097_152L

        /**
         * The most bytes of a batch, below the most bytes a listener takes in one request.
         *
         * @since 1.0.0
         */
        public const val MAX_BATCH_BYTES: Long = 2_097_152L

        /**
         * The bytes of a chunk unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_CHUNK_BYTES: Int = 1_048_576

        /**
         * The most bytes of a chunk.
         *
         * @since 1.0.0
         */
        public const val MAX_CHUNK_BYTES: Int = 2_097_152

        /**
         * How long a call to a peer may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_TIMEOUT: Duration = 5.seconds

        /**
         * The longest a call to a peer may take.
         *
         * @since 1.0.0
         */
        public val MAX_TIMEOUT: Duration = 1.minutes
    }
}
