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

/**
 * The identity of a member of a Raft group, a positive number drawn from the secure randomness of its service. A node
 * that restarts without its state joins under a new identity, so that it never votes twice in a term.
 *
 * @property value the number.
 * @throws IllegalArgumentException when [value] must be positive.
 * @since 1.0.0
 */
@JvmInline
public value class NodeId(public val value: Long) : Comparable<NodeId> {
    init {
        require(value > 0L) { "NodeId must be positive, but was $value" }
    }

    override fun compareTo(other: NodeId): Int = value.compareTo(other.value)

    override fun toString(): String = "NodeId($value)"
}
