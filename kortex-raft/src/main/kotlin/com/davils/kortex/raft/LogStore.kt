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
 * Where a member keeps its entries. Foreign code: what it throws stops the node.
 *
 * @since 1.0.0
 */
public interface LogStore {
    /**
     * Returns the kept entries in their order.
     *
     * @return the entries.
     * @since 1.0.0
     */
    public suspend fun read(): List<Entry>

    /**
     * Keeps entries; they replace every kept entry from the first of them on. Returns only once they are kept.
     *
     * @param entries the entries, contiguous.
     * @since 1.0.0
     */
    public suspend fun write(entries: List<Entry>)

    /**
     * Drops every entry up to a position, which a snapshot replaces.
     *
     * @param through the last position to drop.
     * @since 1.0.0
     */
    public suspend fun compact(through: LogIndex)
}
