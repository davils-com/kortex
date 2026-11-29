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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.raft.internal.Driver
import com.davils.kortex.raft.internal.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.StateFlow
import kotlinx.io.bytestring.ByteString

/**
 * A member of a Raft group, running its core in the scope and on the dispatcher it was made with: it ticks on its own,
 * keeps every state in its storage before it answers, sends through its transport and applies the committed
 * commands to its state machine in their order.
 *
 * Every call suspends and returns its failures as values. A call can be cancelled; an entry it proposed may still
 * be applied. Thread-safe.
 *
 * @since 1.0.0
 */
public class RaftNode internal constructor(
    /**
     * How the node runs.
     *
     * @since 1.0.0
     */
    public val configuration: RaftConfiguration,
    private val driver: Driver,
) {
    /**
     * The identity of the member.
     *
     * @since 1.0.0
     */
    public val id: NodeId get() = configuration.id

    /**
     * The state of the node, updated after every step.
     *
     * @since 1.0.0
     */
    public val status: StateFlow<RaftStatus> get() = driver.status

    /**
     * Loads the storage and starts the node; a second call does nothing.
     *
     * @return nothing, or [RaftFailure.Failed] when the storage or the state machine failed.
     * @since 1.0.0
     */
    public suspend fun start(): Outcome<Unit, RaftFailure> = driver.start()

    /**
     * Hands the node a message of a peer; the node checks it before it acts on it.
     *
     * @param message the message.
     * @return whether it was taken; false when the inbox is full or the node stopped, which Raft tolerates.
     * @since 1.0.0
     */
    public fun receive(message: Message): Boolean = driver.offer(Event.Received(message))

    /**
     * Proposes a command and waits until it is applied here. On a follower the command goes to the leader, which
     * appends it; when the answer of the leader is lost, or the command was applied here before the answer came, the
     * call fails with [RaftFailure.Indeterminate], because the command may still take effect.
     *
     * @param command the command, at most [Limits.MAX_ENTRY_BYTES].
     * @return the result of the state machine, or why the command was refused or lost.
     * @since 1.0.0
     */
    public suspend fun propose(command: ByteString): Outcome<ByteString, RaftFailure> {
        val done = CompletableDeferred<Outcome<ByteString, RaftFailure>>()
        return submitted(Event.Propose(Payload.Command(command), done), done)
    }

    /**
     * Changes the members by one and waits until the change is applied here.
     *
     * @param change the change.
     * @return the members afterwards, or why the change was refused or lost.
     * @since 1.0.0
     */
    public suspend fun change(change: MembershipChange): Outcome<Membership, RaftFailure> {
        val done = CompletableDeferred<Outcome<Membership, RaftFailure>>()
        return submitted(Event.Change(Payload.Change(change), done), done)
    }

    /**
     * Waits until the state machine here holds every command committed before the call, so that a read of it that
     * follows is linearizable.
     *
     * @return the position the state machine applied, or why the read was refused or lost.
     * @since 1.0.0
     */
    public suspend fun read(): Outcome<LogIndex, RaftFailure> {
        val done = CompletableDeferred<Outcome<LogIndex, RaftFailure>>()
        return submitted(Event.Read(done), done)
    }

    /**
     * Hands the leadership of this node to a voter once it holds every entry.
     *
     * @param to the voter.
     * @return nothing once the transfer began, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun transfer(to: NodeId): Outcome<Unit, RaftFailure> {
        val done = CompletableDeferred<Outcome<Unit, RaftFailure>>()
        return submitted(Event.Transfer(to, done), done)
    }

    /**
     * Stops the node; every waiting call fails with [RaftFailure.Stopped].
     *
     * @since 1.0.0
     */
    public suspend fun stop() {
        driver.submit(Event.Stop)
        driver.stop()
    }

    override fun toString(): String = "RaftNode(${id.value})"

    private suspend fun <T> submitted(
        event: Event,
        done: CompletableDeferred<Outcome<T, RaftFailure>>,
    ): Outcome<T, RaftFailure> {
        if (!driver.submit(event)) return Outcome.Failure(RaftFailure.Stopped)
        return done.await()
    }
}
