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
 * The role of a member in its term.
 *
 * @since 1.0.0
 */
public enum class Role {
    /**
     * Follows the leader of its term.
     *
     * @since 1.0.0
     */
    Follower,

    /**
     * Asks whether it would win an election, without starting one.
     *
     * @since 1.0.0
     */
    PreCandidate,

    /**
     * Asks for votes in its term.
     *
     * @since 1.0.0
     */
    Candidate,

    /**
     * Leads its term.
     *
     * @since 1.0.0
     */
    Leader,
}
