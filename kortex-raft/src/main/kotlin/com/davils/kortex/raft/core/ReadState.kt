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
import kotlinx.io.bytestring.ByteString

/**
 * A read the leader confirmed: once the state machine applied [index], the read sees every write committed before
 * it was asked for.
 *
 * @property context the read.
 * @property index the position to wait for.
 * @since 1.0.0
 */
@DavilsInternal
public class ReadState(public val context: ByteString, public val index: LogIndex) {
    override fun toString(): String = "ReadState(${index.value})"
}
