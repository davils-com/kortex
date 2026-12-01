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

package com.davils.kortex.application

/**
 * How an application ended: the exit code of the process and the texts for its standard output and its standard
 * error, created by [application].
 *
 * The texts never carry a secret: the configuration is shown with every secret masked, and a value from the command
 * line or the environment is never shown in a problem.
 *
 * Immutable and thread-safe.
 *
 * @property code the exit code of the process, such as [SUCCESS].
 * @property output the text for the standard output, such as the effective configuration; empty if there is none.
 * @property errors the text for the standard error, such as every problem of the configuration; empty if there is
 * none.
 * @since 1.0.0
 */
public class ApplicationExit internal constructor(
    public val code: Int,
    public val output: String,
    public val errors: String,
) {
    private val facts: List<Any> get() = listOf(code, output, errors)

    /**
     * Compares the code and the texts.
     *
     * @param other the other object.
     * @return `true` if [other] is the same exit.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ApplicationExit && facts == other.facts

    /**
     * Hashes the code and the texts.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the code and the lengths of the texts.
     *
     * @return the exit as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ApplicationExit(code=$code, output=${output.length} characters, errors=${errors.length} characters)"

    /**
     * The exit codes of an application, those of `sysexits.h`.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The application ended as asked.
         *
         * @since 1.0.0
         */
        public const val SUCCESS: Int = 0

        /**
         * The command line was wrong.
         *
         * @since 1.0.0
         */
        public const val USAGE: Int = 64

        /**
         * The service failed to start.
         *
         * @since 1.0.0
         */
        public const val SOFTWARE: Int = 70

        /**
         * The configuration was wrong or refused.
         *
         * @since 1.0.0
         */
        public const val CONFIGURATION: Int = 78
    }
}
