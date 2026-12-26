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

package com.davils.kortex.addon.authguard

/**
 * How strongly a user proved who they are, from the weakest to the strongest.
 *
 * A token carries the level of its session as the claim `acr`, and an operation may demand a level: a caller below it
 * is asked to sign in again with a stronger factor, as RFC 9470 describes it.
 *
 * @property reference the value of the claim `acr`.
 * @since 1.0.0
 */
public enum class Assurance(public val reference: String) {
    /**
     * One factor, such as a password.
     *
     * @since 1.0.0
     */
    Single("urn:davils:kortex:acr:single"),

    /**
     * Two different factors, such as a password and a code of an authenticator.
     *
     * @since 1.0.0
     */
    Multiple("urn:davils:kortex:acr:multiple"),

    /**
     * A passkey that verified its user, which no copied website can ask for.
     *
     * @since 1.0.0
     */
    PhishingResistant("urn:davils:kortex:acr:phishing-resistant"),
    ;

    /**
     * Tells whether this level is at least [demanded].
     *
     * @param demanded the level an operation demands.
     * @return `true` if it is.
     * @since 1.0.0
     */
    public fun satisfies(demanded: Assurance): Boolean = this >= demanded

    /**
     * Reads the levels of tokens.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Returns the level the claim `acr` names.
         *
         * @param reference the value of the claim.
         * @return the level, or `null` if no level has it.
         * @since 1.0.0
         */
        public fun of(reference: String): Assurance? = entries.firstOrNull { level -> level.reference == reference }
    }
}
