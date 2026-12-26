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

package com.davils.kortex.addon.redis

import kotlinx.serialization.Serializable

/**
 * How the servers a service reaches belong together.
 *
 * @since 1.0.0
 */
@Serializable
public enum class RedisTopology {
    /**
     * One server, and its replicas if some serve reads.
     *
     * @since 1.0.0
     */
    Single,

    /**
     * A cluster, whose primaries share the keys.
     *
     * @since 1.0.0
     */
    Cluster,

    /**
     * A primary that Redis Sentinel watches and replaces.
     *
     * @since 1.0.0
     */
    Sentinel,
}
