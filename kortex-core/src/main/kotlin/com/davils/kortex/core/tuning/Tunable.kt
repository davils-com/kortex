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

@file:OptIn(ExperimentalAtomicApi::class, DavilsInternal::class)

package com.davils.kortex.core.tuning

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.configuration.internal.SecretWalk
import com.davils.kortex.core.tuning.internal.AcceptedPatches
import com.davils.kortex.core.tuning.internal.PatchLayer
import com.davils.kortex.core.tuning.internal.TuningSignals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign

/**
 * A section of the configuration that follows the patches of its [TuningSource]s while the service runs; see
 * [tunable].
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public class Tunable<M> internal constructor(baseline: M, private val signals: TuningSignals? = null) {
    private val current: MutableStateFlow<M> = MutableStateFlow(baseline)
    private val refused: AtomicInt = AtomicInt(0)
    private var accepted: AcceptedPatches = AcceptedPatches.None

    /**
     * The value of the section: the configuration the service started with, changed by the last valid patch.
     *
     * @since 1.0.0
     */
    public val value: StateFlow<M> = current.asStateFlow()

    /**
     * The patches refused so far because the section did not allow their result or could not take it over, or because
     * they reached a secret or a key the section does not have.
     *
     * @since 1.0.0
     */
    public val rejections: Int get() = refused.load()

    internal suspend fun apply(
        definition: ConfigDefinition<M>,
        baseline: M,
        patch: RemotePatch?,
        layer: PatchLayer = PatchLayer.Only,
        isApplicable: (M) -> Boolean = { _ -> true },
    ) {
        val next = accepted.with(layer, patch)
        if (next.isEmpty) {
            accepted = next
            return current.emit(baseline)
        }
        val stacks = next.patches.indices.map { last -> next.patches.take(last + 1) }
        val trials = stacks.map { stack ->
            trialOf(definition = definition, baseline = baseline, stack = stack, isApplicable = isApplicable)
        }
        val broken = trials.firstOrNull { trial -> trial.value == null }
        broken?.let { trial ->
            refuse(section = definition.id, patch = patch ?: next.patches.last(), found = trial.diagnostics)
        }
        val value = trials.last().value.takeIf { broken == null }
        value?.let { found ->
            accepted = next
            current.emit(found.value)
        }
        patch?.let { heard -> isolated { layer.source?.acknowledge(definition.id, heard, value != null) } }
    }

    private suspend fun trialOf(
        definition: ConfigDefinition<M>,
        baseline: M,
        stack: List<RemotePatch>,
        isApplicable: (M) -> Boolean,
    ): Trial<M> {
        val readings = stack.map { found ->
            ConfigLayers.json(definition, found.patch, ConfigOrigin.Remote(found.source, found.revision))
        }
        val layers = readings.flatMap { reading -> reading.layers }
        val outcome = attempted { definition.resolver { defaults = baseline }.resolve(layers) }
        val resolved = outcome.getOrNull()
        val isRead = readings.all { reading -> reading.layers.isNotEmpty() }
        val result = (resolved as? Resolution.Resolved<M>).takeIf { isRead }
        val problems = result?.let { ok ->
            val isTaken = isolated { isApplicable(ok.value) }.getOrNull() == true
            problemsOf(definition = definition, baseline = baseline, result = ok, isTaken = isTaken)
        }
        val told = listOfNotNull(resolved).flatMap(Resolution<M>::diagnostics)
        val diagnostics = readings.flatMap { reading -> reading.diagnostics } + told + problems.orEmpty()
        return Trial(value = result.takeIf { problems.isNullOrEmpty() }, diagnostics = diagnostics)
    }

    private fun problemsOf(
        definition: ConfigDefinition<M>,
        baseline: M,
        result: Resolution.Resolved<M>,
        isTaken: Boolean,
    ): List<ConfigDiagnostic> {
        val untaken = listOf(startOnly).filterNot { isTaken }
        return secretsTouched(definition, baseline, result.value) + strayOf(result) + untaken
    }

    private fun secretsTouched(definition: ConfigDefinition<M>, baseline: M, result: M): List<ConfigDiagnostic> {
        if (!definition.containsSecrets()) return emptyList()
        val touched = isolated {
            val before = SecretWalk.secretsOf(definition.serializer, baseline)
            val after = SecretWalk.secretsOf(definition.serializer, result)
            (before.keys + after.keys).filter { pointer -> before[pointer] != after[pointer] }
        }
        return touched.getOrDefault(listOf(JsonPointer.ROOT)).map { pointer ->
            problemOf(pointer, ConfigurationViolationCodes.REMOTE_SECRET, "A patch never sets or removes a secret")
        }
    }

    private fun strayOf(result: Resolution.Resolved<M>): List<ConfigDiagnostic> = result.unknown.map { pointer ->
        problemOf(pointer, ConfigurationViolationCodes.UNKNOWN, "The section has no such key")
    }

    private fun refuse(section: String, patch: RemotePatch, found: List<ConfigDiagnostic>) {
        refused += 1
        val errors = found.filter { diagnostic -> diagnostic.isError }
        val problems = errors.take(MAX_PROBLEMS).map { diagnostic ->
            SafeText.quoted(diagnostic.pointer.toString()) + " [${diagnostic.code}]"
        }
        val event = TuningEvent.PatchRefused(
            section = section,
            source = SafeText.text(patch.source),
            revision = patch.revision,
            problems = problems,
        )
        signals?.refused(event)
    }

    override fun toString(): String = "Tunable(rejections=$rejections)"

    private class Trial<M>(val value: Resolution.Resolved<M>?, val diagnostics: List<ConfigDiagnostic>)

    private companion object {
        const val MAX_PROBLEMS: Int = 16

        val startOnly: ConfigDiagnostic = problemOf(
            pointer = JsonPointer.ROOT,
            code = ConfigurationViolationCodes.INVALID,
            message = "The patch changes a field that is only read at the start",
        )

        fun problemOf(pointer: JsonPointer, code: ViolationCode, message: String): ConfigDiagnostic =
            ConfigDiagnostic(pointer = pointer, code = code, severity = Severity.Error, message = message)
    }
}

/**
 * Starts a [Tunable] of [definition] in an addon: its value is [baseline] changed by the latest patch of the section
 * from each of [sources], laid over each other in the order of [sources], so that a later source wins where two set the
 * same key and none undoes what another one set; each must be valid on top of the ones before it. A patch whose result
 * the section does not allow, that names a key the section does not have, that sets or removes a secret or that is
 * larger than konfig allows is refused and the last good patch of its source stays; a patch of `null` withdraws the
 * patch of its source, and [baseline] applies once no source has one. Only the source a patch came from learns whether
 * it was applied.
 *
 * A refusal is not silent: the addon publishes [TuningEvent.PatchRefused] with the places the section refused, and the
 * meter `kortex.tuning.refusals` counts it by section. The section follows the patches until the addon stops.
 *
 * @param M the model of the section.
 * @param definition the section.
 * @param baseline the configuration the service started with.
 * @param sources where the patches come from.
 * @param isApplicable whether the addon can take over a value while it runs; a patch whose result it cannot take over,
 * such as one of a field that is only read at the start, is refused. By default every valid value.
 * @return the section.
 * @since 1.0.0
 */
public fun <M> AddonContext.tunable(
    definition: ConfigDefinition<M>,
    baseline: M,
    sources: List<TuningSource>,
    isApplicable: (M) -> Boolean = { _ -> true },
): Tunable<M> {
    val tunable = Tunable(baseline = baseline, signals = TuningSignals(events = events, meters = meters))
    scope.launch {
        tunable.follow(definition = definition, baseline = baseline, sources = sources, isApplicable = isApplicable)
    }
    return tunable
}

/**
 * Starts a [Tunable] of [definition] in [scope] without an addon, such as in a test of a section. It only counts its
 * refusals in [Tunable.rejections] and tells the sources; an addon uses the other [tunable], which also reports them.
 *
 * @param M the model of the section.
 * @param definition the section.
 * @param baseline the configuration the service started with.
 * @param sources where the patches come from.
 * @param scope the scope that follows the patches until it ends.
 * @param isApplicable whether the addon can take over a value while it runs; a patch whose result it cannot take over,
 * such as one of a field that is only read at the start, is refused. By default every valid value.
 * @return the section.
 * @since 1.0.0
 */
@DavilsInternal
public fun <M> tunable(
    definition: ConfigDefinition<M>,
    baseline: M,
    sources: List<TuningSource>,
    scope: CoroutineScope,
    isApplicable: (M) -> Boolean = { _ -> true },
): Tunable<M> {
    val tunable = Tunable(baseline)
    scope.launch {
        tunable.follow(definition = definition, baseline = baseline, sources = sources, isApplicable = isApplicable)
    }
    return tunable
}

private suspend fun <M> Tunable<M>.follow(
    definition: ConfigDefinition<M>,
    baseline: M,
    sources: List<TuningSource>,
    isApplicable: (M) -> Boolean,
) {
    val patches = sources.mapIndexed { position, source ->
        val layer = PatchLayer(position = position, source = source)
        val flow = isolated { source.patchesOf(definition.id) }.getOrNull() ?: emptyFlow()
        val layered = flow.map { patch -> layer to patch }
        layered.catch { _ -> }
    }
    patches.merge().collect { (layer, patch) ->
        apply(
            definition = definition,
            baseline = baseline,
            patch = patch,
            layer = layer,
            isApplicable = isApplicable,
        )
    }
}
