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

package com.davils.kortex.addon.filesystem

/**
 * Who may write to the directory of a mount besides the service, as its permissions on the disk say. Whoever may write
 * there decides what the service reads, so a directory that more may write to than its mount expects ends the start.
 *
 * @since 1.0.0
 */
public enum class MountWriters {
    /**
     * Only the owner of the directory.
     *
     * @since 1.0.0
     */
    Owner,

    /**
     * The group of the directory as well, such as in a volume of Kubernetes with an `fsGroup`.
     *
     * @since 1.0.0
     */
    Group,

    /**
     * Everyone who reaches the directory, such as in a volume of Kubernetes whose directory has the mode `0777` and
     * that nothing else mounts.
     *
     * @since 1.0.0
     */
    Everyone,
}
