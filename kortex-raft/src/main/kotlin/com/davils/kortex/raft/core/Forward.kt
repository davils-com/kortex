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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Term
import kotlinx.io.bytestring.ByteString

/**
 * The answer of the leader to a command a follower forwarded.
 *
 * @property context the proposal.
 * @property index the position the leader appended the command at; zero when it was refused.
 * @property term the term of that entry.
 * @property isRejected whether the leader refused the command, which then never takes effect.
 * @since 1.0.0
 */
@DavilsInternal
public class Forward(
    public val context: ByteString,
    public val index: LogIndex,
    public val term: Term,
    public val isRejected: Boolean,
) {
    override fun toString(): String = "Forward(${index.value}, rejected=$isRejected)"
}
