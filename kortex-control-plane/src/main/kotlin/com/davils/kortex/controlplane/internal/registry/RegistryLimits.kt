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

package com.davils.kortex.controlplane.internal.registry

internal object RegistryLimits {
    const val MAX_VALUE_BYTES: Int = 1024 * 1024
    const val MAX_LISTED: Int = 100_000
    const val PAGE_SIZE: Int = 1_000
    const val MAX_PAGE_BYTES: Int = 8 * 1024 * 1024
    const val MAX_INSTANCE_BYTES: Int = 64 * 1024
    const val MAX_INSTANCES: Int = 90_000
    const val MAX_LABEL_KEY: Int = 128
}
