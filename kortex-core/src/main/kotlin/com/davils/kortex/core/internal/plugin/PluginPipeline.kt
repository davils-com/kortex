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

package com.davils.kortex.core.internal.plugin

import com.davils.knot.shutdown.Shutdown
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.random.Entropy
import com.davils.kortex.core.ServiceIdentity
import com.davils.kortex.core.plugin.Pipeline
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock
import kotlin.time.TimeSource

internal class PluginPipeline(
    override val identity: ServiceIdentity,
    override val scope: CoroutineScope,
    override val dispatcher: CoroutineDispatcher,
    override val events: EventBus,
    override val meters: MeterRegistry,
    override val tracer: Tracer,
    override val clock: Clock,
    override val timeSource: TimeSource.WithComparableMarks,
    override val entropy: Entropy,
    override val shutdown: Shutdown,
) : Pipeline {
    override fun toString(): String = "Pipeline(${identity.name})"
}
