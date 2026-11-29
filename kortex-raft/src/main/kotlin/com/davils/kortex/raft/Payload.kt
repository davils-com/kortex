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

import kotlinx.io.bytestring.ByteString

/**
 * What an entry of the log carries.
 *
 * @since 1.0.0
 */
public sealed interface Payload {
    /**
     * Nothing: the entry a new leader appends to commit the entries of the terms before it.
     *
     * @since 1.0.0
     */
    public object Empty : Payload {
        override fun toString(): String = "Empty"
    }

    /**
     * A command for the state machine.
     *
     * @property data the command, at most [Limits.MAX_ENTRY_BYTES]; never shown.
     * @since 1.0.0
     */
    public class Command(public val data: ByteString) : Payload {
        override fun equals(other: Any?): Boolean = other is Command && other.data == data

        override fun hashCode(): Int = data.hashCode()

        override fun toString(): String = "Command(${data.size} bytes)"
    }

    /**
     * The members of a new group, the first entry of every member that started it; a member that joins later learns
     * its group from it.
     *
     * @property membership the members.
     * @since 1.0.0
     */
    public class Members(public val membership: Membership) : Payload {
        override fun equals(other: Any?): Boolean = other is Members && other.membership == membership

        override fun hashCode(): Int = membership.hashCode()

        override fun toString(): String = "Members($membership)"
    }

    /**
     * A change of the members, which takes effect once it is committed and applied.
     *
     * @property change the change.
     * @since 1.0.0
     */
    public class Change(public val change: MembershipChange) : Payload {
        override fun equals(other: Any?): Boolean = other is Change && other.change == change

        override fun hashCode(): Int = change.hashCode()

        override fun toString(): String = "Change($change)"
    }
}
