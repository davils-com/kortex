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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * Another member of the group and how it is reached, as [RaftGroupBuilder.peer] describes it.
 *
 * @property node the identity of the member.
 * @property principal the principal it calls as, such as its SPIFFE id; a message that claims to come from the member
 * is dropped unless this principal sent it.
 * @property via the target of the plugin `Clients` that reaches it.
 * @since 1.0.0
 */
public class RaftPeer internal constructor(
    public val node: NodeId,
    public val principal: String,
    public val via: String,
) :
    Validatable {
    override fun ValidationScope.validate() {
        if (principal.isBlank()) fail(::principal, "must name the principal of the member", ViolationCodes.MISSING)
        if (via.isBlank()) fail(::via, "must name the target that reaches the member", ViolationCodes.MISSING)
    }

    override fun toString(): String = "RaftPeer(${node.value}, via=$via)"
}
