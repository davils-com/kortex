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
 * The instance of a plugin another plugin declared it needs, as [PluginSetup.requires] and [PluginSetup.optional]
 * return it.
 *
 * Thread-safe.
 *
 * @param D the instance, or its nullable form for an optional dependency.
 * @since 1.0.0
 */
public interface Dependency<out D> {
    /**
     * Returns the instance of the plugin.
     *
     * @return the instance, or null for an optional dependency that is not installed.
     * @throws IllegalStateException when it is called before the plugin that declared the dependency starts.
     * @since 1.0.0
     */
    public fun get(): D
}
