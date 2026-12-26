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

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.violation.Violation
import com.davils.krypt.keystore.material.MaterialFailure

/**
 * Why a [Section] could not turn its model into the configuration of its addon. Every problem names the place in the
 * section it belongs to, as a JSON pointer such as `/tls/identity`.
 *
 * @since 1.0.0
 */
public sealed interface SectionProblem {
    /**
     * The place in the section, such as `/tls/identity`.
     *
     * @since 1.0.0
     */
    public val at: String

    /**
     * The key material at [at] could not be loaded.
     *
     * @property at the place of the material in the section.
     * @property failure why it could not be loaded.
     * @since 1.0.0
     */
    public class Material(override val at: String, public val failure: MaterialFailure) : SectionProblem {
        private val facts: List<Any> get() = listOf(at, failure)

        /**
         * Compares the place and the failure.
         *
         * @param other the other object.
         * @return `true` if [other] is the same problem.
         * @since 1.0.0
         */
        override fun equals(other: Any?): Boolean = other is Material && facts == other.facts

        /**
         * Hashes the place and the failure.
         *
         * @return the hash code.
         * @since 1.0.0
         */
        override fun hashCode(): Int = facts.hashCode()

        /**
         * Shows the place, escaped, and the failure.
         *
         * @return the problem as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Material(at=${SafeText.quoted(at)}, failure=$failure)"
    }

    /**
     * What the section built from the value at [at] broke a rule, such as a TLS configuration without an identity for
     * a server.
     *
     * @property at the place of the value in the section.
     * @param violations what was broken.
     * @since 1.0.0
     */
    public class Refused(override val at: String, violations: List<Violation>) : SectionProblem {
        /**
         * What was broken.
         *
         * @since 1.0.0
         */
        public val violations: List<Violation> = violations.immutableList()

        private val facts: List<Any> get() = listOf(at, this.violations)

        /**
         * Compares the place and the violations.
         *
         * @param other the other object.
         * @return `true` if [other] is the same problem.
         * @since 1.0.0
         */
        override fun equals(other: Any?): Boolean = other is Refused && facts == other.facts

        /**
         * Hashes the place and the violations.
         *
         * @return the hash code.
         * @since 1.0.0
         */
        override fun hashCode(): Int = facts.hashCode()

        /**
         * Shows the place, escaped, and the number of violations.
         *
         * @return the problem as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Refused(at=${SafeText.quoted(at)}, violations=${violations.size})"
    }

    /**
     * Several trust domains share the several authorities at [at], so that each of these authorities could vouch for
     * the services of every one of these trust domains. The material names the anchors of each trust domain in
     * [TlsMaterial.domainAnchors] instead.
     *
     * @property at the place of the shared anchors in the section.
     * @since 1.0.0
     */
    public class SharedAnchors(override val at: String) : SectionProblem {
        private val facts: List<Any> get() = listOf(at)

        /**
         * Compares the place.
         *
         * @param other the other object.
         * @return `true` if [other] is the same problem.
         * @since 1.0.0
         */
        override fun equals(other: Any?): Boolean = other is SharedAnchors && facts == other.facts

        /**
         * Hashes the place.
         *
         * @return the hash code.
         * @since 1.0.0
         */
        override fun hashCode(): Int = facts.hashCode()

        /**
         * Shows the place, escaped.
         *
         * @return the problem as text.
         * @since 1.0.0
         */
        override fun toString(): String = "SharedAnchors(at=${SafeText.quoted(at)})"
    }

    /**
     * The section names something at [at] that the code did not bind, such as a job without an action.
     *
     * @property at the place in the section.
     * @since 1.0.0
     */
    public class Unbound(override val at: String) : SectionProblem {
        private val facts: List<Any> get() = listOf(at)

        /**
         * Compares the place.
         *
         * @param other the other object.
         * @return `true` if [other] is the same problem.
         * @since 1.0.0
         */
        override fun equals(other: Any?): Boolean = other is Unbound && facts == other.facts

        /**
         * Hashes the place.
         *
         * @return the hash code.
         * @since 1.0.0
         */
        override fun hashCode(): Int = facts.hashCode()

        /**
         * Shows the place, escaped.
         *
         * @return the problem as text.
         * @since 1.0.0
         */
        override fun toString(): String = "Unbound(at=${SafeText.quoted(at)})"
    }
}
