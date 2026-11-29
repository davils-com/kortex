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

package com.davils.kortex.core.health

/**
 * The probe a health indicator counts towards, in the sense of the probes of Kubernetes.
 *
 * @since 1.0.0
 */
public enum class Probe {
    /**
     * Whether the service lives; a failing liveness means it cannot recover by itself and must be restarted.
     *
     * @since 1.0.0
     */
    Liveness,

    /**
     * Whether the service is ready for traffic; a failing readiness takes it out of the endpoints, nothing more.
     *
     * @since 1.0.0
     */
    Readiness,

    /**
     * Whether the service has started.
     *
     * @since 1.0.0
     */
    Startup,
}
