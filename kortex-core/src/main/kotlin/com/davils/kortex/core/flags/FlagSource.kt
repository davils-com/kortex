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

package com.davils.kortex.core.flags

import kotlinx.coroutines.flow.Flow

/**
 * Where the definitions of the flags of a service come from while it runs, such as the flags of the control plane
 * that the agent watches. A plugin contributes it under [FlagSources].
 *
 * Foreign code: a call of it runs contained, and a flow of it that fails keeps the definitions it delivered last.
 *
 * @since 1.0.0
 */
public fun interface FlagSource {
    /**
     * Returns the definitions of the flags of this service and every later set of them.
     *
     * @return the definitions, the current ones first.
     * @since 1.0.0
     */
    public fun definitions(): Flow<Collection<FlagDefinition>>
}
