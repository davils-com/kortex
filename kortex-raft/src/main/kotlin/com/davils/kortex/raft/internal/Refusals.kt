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

package com.davils.kortex.raft.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.RaftFailure
import com.davils.kortex.raft.core.Refusal

internal fun failureOf(refusal: Refusal, leader: NodeId?): RaftFailure = when (refusal) {
    Refusal.NotLeader -> RaftFailure.NotLeader(leader)
    Refusal.TransferInProgress -> RaftFailure.TransferInProgress
    Refusal.ChangePending -> RaftFailure.ChangePending
    Refusal.InvalidChange, Refusal.InvalidIndex -> RaftFailure.InvalidChange
    Refusal.TooLarge -> RaftFailure.TooLarge
}
