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

package com.davils.kortex.configuration

import com.davils.knot.configuration.core.ConfigDefinition
import com.davils.kore.core.outcome.Outcome

/**
 * The part of the configuration of a service that one plugin reads: a [definition] of knot for its model and the
 * preparation that turns a validated model into the configuration of the plugin, created by [section].
 *
 * A section lives next to its plugin, such as `EtcdSection` next to `Etcd`. It does no I/O of its own: the model was
 * read and validated by knot, and key material is loaded through the [Materials] of the application.
 *
 * Immutable and thread-safe.
 *
 * @param M the model of the section.
 * @param B the builder of the configuration of the plugin.
 * @property definition the definition of the model, whose id names the section.
 * @param plaintext tells whether a model turns TLS off.
 * @param preparation turns a validated model into the steps that set the builder.
 * @since 1.0.0
 */
public class Section<M, B> internal constructor(
    public val definition: ConfigDefinition<M>,
    private val plaintext: (M) -> Boolean,
    private val preparation: suspend Preparing<B>.(M) -> Unit,
) {
    /**
     * The id of the section, such as `etcd`.
     *
     * @since 1.0.0
     */
    public val id: String get() = definition.id

    /**
     * Tells whether [model] turns TLS off somewhere, such as a database reached in plain text, so that an application
     * can refuse it in production.
     *
     * @param model the validated model.
     * @return `true` if the model turns TLS off.
     * @since 1.0.0
     */
    public fun isPlaintext(model: M): Boolean = plaintext(model)

    /**
     * Turns [model] into the configuration of the plugin, loading its key material through [materials].
     *
     * @param model the validated model.
     * @param materials loads the key material of the application.
     * @return the configuration, or every problem of the section.
     * @since 1.0.0
     */
    public suspend fun prepare(model: M, materials: Materials): Outcome<Configured<B>, SectionFailure> {
        val preparing = Preparing<B>(materials)
        preparing.preparation(model)
        val problems = preparing.problems
        if (problems.isNotEmpty()) return Outcome.Failure(SectionFailure(section = id, problems = problems))
        return Outcome.Success(Configured(section = id, steps = preparing.configured))
    }

    /**
     * Shows the id.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Section($id)"
}

/**
 * Declares the section of the model [definition] describes.
 *
 * ```kotlin
 * val EtcdSection = section<EtcdModel, EtcdBuilder>(configuration("etcd")) { model ->
 *     val context = context(TlsRole.Client, model.tls, at = "/tls") { applicationProtocols = listOf("h2") }
 *     configure {
 *         context?.let { found -> tls = found }
 *         client { endpoints(*model.endpoints.toTypedArray()) }
 *     }
 * }
 * ```
 *
 * @param M the model of the section.
 * @param B the builder of the configuration of the plugin.
 * @param definition the definition of the model.
 * @param isPlaintext tells whether a model turns TLS off; never by default.
 * @param prepare turns a validated model into the steps that set the builder.
 * @return the section.
 * @since 1.0.0
 */
public fun <M, B> section(
    definition: ConfigDefinition<M>,
    isPlaintext: (M) -> Boolean = { false },
    prepare: suspend Preparing<B>.(M) -> Unit,
): Section<M, B> = Section(definition = definition, plaintext = isPlaintext, preparation = prepare)
