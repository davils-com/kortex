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

package com.davils.kortex.core.plugin

/**
 * Everything the plugins of a service contributed under one key, as [PluginSetup.collect] returns it.
 *
 * Thread-safe. The contributions are complete once every setup ran and never change afterwards.
 *
 * @param T the type of the contributions.
 * @since 1.0.0
 */
public interface Contributions<out T : Any> {
    /**
     * Returns the contributions in the order of the installation of the plugins that made them.
     *
     * @return the contributions.
     * @throws IllegalStateException when it is called before every setup of the service ran.
     * @since 1.0.0
     */
    public fun all(): List<T>
}
