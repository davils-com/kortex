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

package com.davils.kortex.core

/**
 * Why a listener of Kortex refused a call before any work began, sent in the header [HEADER] of the answer. A caller
 * may retry a call refused for [Overload] or [Drain] on another instance, even an unsafe one, because it provably did
 * nothing; a call refused for [Deadline] is never retried.
 *
 * @property token the text of the reason in [HEADER].
 * @since 1.0.0
 */
public enum class Rejection(public val token: String) {
    /**
     * Too little of the deadline of the call remained to start it; answered with 504.
     *
     * @since 1.0.0
     */
    Deadline("deadline"),

    /**
     * The listener sheds load; answered with 503 and `Retry-After`.
     *
     * @since 1.0.0
     */
    Overload("overload"),

    /**
     * The service drains for its shutdown; answered with 503 and `Retry-After`.
     *
     * @since 1.0.0
     */
    Drain("drain"),
    ;

    /**
     * The header and the reading of a reason.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the header that carries the reason.
         *
         * @since 1.0.0
         */
        public const val HEADER: String = "kortex-rejection"

        private const val MAX_LENGTH: Int = 16

        /**
         * Reads a reason exactly as written in [token].
         *
         * @param text the value of the header, which may come from a peer.
         * @return the reason, or null when [text] names none.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): Rejection? {
            val bounded = text.takeIf { found -> found.length <= MAX_LENGTH } ?: return null
            return entries.firstOrNull { reason -> reason.token == bounded }
        }
    }
}
