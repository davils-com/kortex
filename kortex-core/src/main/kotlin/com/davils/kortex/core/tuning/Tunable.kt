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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.core.tuning

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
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
public class Tunable<M> internal constructor(baseline: M) {
    private val current: MutableStateFlow<M> = MutableStateFlow(baseline)
    private val refused: AtomicInt = AtomicInt(0)

    /**
     * The value of the section: the configuration the service started with, changed by the last valid patch.
     *
     * @since 1.0.0
     */
    public val value: StateFlow<M> = current.asStateFlow()

    /**
     * The patches refused so far because the section did not allow their result, or because they reached a secret.
     *
     * @since 1.0.0
     */
    public val rejections: Int get() = refused.load()

    internal suspend fun apply(
        definition: ConfigDefinition<M>,
        baseline: M,
        patch: RemotePatch?,
        sources: List<TuningSource>,
    ) {
        if (patch == null) return current.emit(baseline)
        val reading = ConfigLayers.json(definition, patch.patch, ConfigOrigin.Remote(patch.source, patch.revision))
        val resolved = attempted { definition.resolver { defaults = baseline }.resolve(reading.layers) }
        val found = (resolved.getOrNull() as? Resolution.Resolved<M>)?.takeIf { reading.layers.isNotEmpty() }
        if (found == null) refused += 1
        found?.let { ok -> current.emit(ok.value) }
        sources.forEach { source -> isolated { source.acknowledge(definition.id, patch, found != null) } }
    }

    override fun toString(): String = "Tunable(rejections=$rejections)"
}

/**
 * Starts a [Tunable] of [definition]: its value is [baseline] changed by the latest patch of the section from any of
 * [sources]. A patch whose result the section does not allow, that reaches a secret or that is larger than konfig
 * allows is refused and the last good value stays; a patch of `null` restores [baseline].
 *
 * @param M the model of the section.
 * @param definition the section.
 * @param baseline the configuration the service started with.
 * @param sources where the patches come from.
 * @param scope the scope that follows the patches until it ends.
 * @return the section.
 * @since 1.0.0
 */
public fun <M> tunable(
    definition: ConfigDefinition<M>,
    baseline: M,
    sources: List<TuningSource>,
    scope: CoroutineScope,
): Tunable<M> {
    val tunable = Tunable(baseline)
    val patches = sources.map { source ->
        val flow = isolated { source.patchesOf(definition.id) }.getOrNull() ?: emptyFlow()
        flow.catch { _ -> }
    }
    scope.launch {
        patches.merge().collect { patch ->
            tunable.apply(definition = definition, baseline = baseline, patch = patch, sources = sources)
        }
    }
    return tunable
}
