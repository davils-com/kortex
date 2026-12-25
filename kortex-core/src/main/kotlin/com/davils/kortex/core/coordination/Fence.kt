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

package com.davils.kortex.core.coordination

/**
 * The token of one tenure of a lease. Every tenure gets a larger one than every tenure before, so that a holder that
 * lost the lease can no longer write with its old fence.
 *
 * On etcd a fence is a revision, so that this holds only as long as the revision does not go back: restore a backup of
 * etcd with `--bump-revision` and `--mark-compacted`.
 *
 * @property token the token, at least 1.
 * @since 1.0.0
 */
@JvmInline
public value class Fence(public val token: Long) {
    init {
        require(token >= 1L) { "A fence is at least 1" }
    }
}
