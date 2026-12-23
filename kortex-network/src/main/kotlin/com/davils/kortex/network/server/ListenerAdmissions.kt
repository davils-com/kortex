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

package com.davils.kortex.network.server

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kapi.runtime.server.admission.OperationAdmission
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.server.internal.admission.admissionOf

/**
 * Builds the admission a listener of [exposure] runs with its default settings, on the telemetry, the randomness and
 * the time of [context], so that the benchmarks of Kortex can measure it.
 *
 * Shared between the modules of Kortex; not meant for consumers. The admission is thread-safe.
 *
 * @param context the context of an addon of the service.
 * @param exposure the kind of the listener.
 * @return the admission.
 * @since 1.0.0
 */
@DavilsInternal
public fun listenerAdmissionOf(context: AddonContext, exposure: Exposure): OperationAdmission {
    val settings = when (exposure) {
        Exposure.Public -> Admission.PUBLIC
        Exposure.Mesh -> Admission.MESH
        Exposure.Ipc -> Admission.IPC
        Exposure.Bootstrap -> Admission.BOOTSTRAP
    }
    return admissionOf(context = context, exposure = exposure, settings = settings)
}
