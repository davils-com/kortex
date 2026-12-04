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

package com.davils.kortex.core.kontext

import com.davils.kontext.core.Profile

/**
 * The profiles of the containers of Kortex. A module declares a variant per profile, such as a live and a mock
 * implementation of a downstream service, and [KontextBuilder.profile] picks one for the whole service.
 *
 * @since 1.0.0
 */
public object Profiles {
    /**
     * The real implementations; the profile of a service unless another one is set.
     *
     * @since 1.0.0
     */
    public val LIVE: Profile = Profile("live")

    /**
     * Implementations that reach nothing outside the process, for local development and tests.
     *
     * @since 1.0.0
     */
    public val MOCK: Profile = Profile("mock")
}
