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

package com.davils.kortex.controlplane.internal.cache

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.ObservationSink

private const val KIND: String = "kind"
private const val ITEMS: String = "The resources each cache of the control plane holds."
private const val UNREADABLE: String = "The entries of each kind in etcd that are no resource and that nobody sees."
private const val REVISION: String = "The revision of etcd each cache of the control plane has seen."
private const val WATCHERS: String = "The watches each cache of the control plane serves."
private const val EVICTIONS: String = "The watches each cache evicted because they fell behind."
private const val RESYNCS: String = "The times each cache synced again after it lost the history of etcd."

internal fun MeterRegistry.observe(caches: List<Cache<*>>) {
    val items = valuesOf(caches) { cache ->
        cache.snapshot.items.size
            .toLong()
    }
    val unreadable = valuesOf(caches) { cache ->
        cache.snapshot.unreadable.size
            .toLong()
    }
    val revisions = valuesOf(caches) { cache -> cache.snapshot.revision }
    val watchers = valuesOf(caches) { cache -> cache.watchers.toLong() }
    val evictions = valuesOf(caches) { cache -> cache.evictions.toLong() }
    val resyncs = valuesOf(caches) { cache -> cache.resyncs.toLong() }
    observedGauge(name = "kortex.controlplane.cache.items", configure = described(ITEMS), observe = items)
    observedGauge(
        name = "kortex.controlplane.cache.unreadable",
        configure = described(UNREADABLE),
        observe = unreadable,
    )
    observedGauge(name = "kortex.controlplane.cache.revision", configure = described(REVISION), observe = revisions)
    observedGauge(name = "kortex.controlplane.watch.subscribers", configure = described(WATCHERS), observe = watchers)
    observedCounter(name = "kortex.controlplane.watch.evictions", configure = described(EVICTIONS), observe = evictions)
    observedCounter(name = "kortex.controlplane.cache.resyncs", configure = described(RESYNCS), observe = resyncs)
}

private fun described(text: String): FamilyBuilder.() -> Unit = {
    description = text
    labelKeys(KIND)
}

private fun valuesOf(caches: List<Cache<*>>, read: (Cache<*>) -> Long): ObservationSink.() -> Unit = {
    caches.forEach { cache -> observe(read(cache).toDouble(), cache.kindName) }
}
