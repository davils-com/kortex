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

package com.davils.kortex.core.tuning

import kotlinx.coroutines.flow.Flow

/**
 * Where the patches of the sections of a service come from while it runs, such as the configs of the control plane
 * that the agent watches. An addon contributes it under [TuningSources]; the order of its extension decides which
 * source wins where two patch the same key, the later one.
 *
 * Foreign code: a call of it runs contained, and a flow of it that fails ends the patches of that section, so that
 * the last good value stays.
 *
 * @since 1.0.0
 */
public fun interface TuningSource {
    /**
     * Returns the patch of [section] and every later one; `null` when the section has none, so that the configuration
     * the service started with applies.
     *
     * @param section the id of the section, such as `clients`.
     * @return the patches, the current one first.
     * @since 1.0.0
     */
    public fun patchesOf(section: String): Flow<RemotePatch?>

    /**
     * Learns whether [section] applied [patch] of this source or refused it; ignored by default.
     *
     * @param section the id of the section.
     * @param patch the patch, as this source delivered it.
     * @param isApplied whether the section applied it.
     * @since 1.0.0
     */
    public fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean): Unit = Unit
}
