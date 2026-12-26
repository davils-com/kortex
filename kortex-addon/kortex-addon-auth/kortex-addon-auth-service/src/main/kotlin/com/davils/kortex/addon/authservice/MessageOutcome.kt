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

package com.davils.kortex.addon.authservice

/**
 * What became of a message a [MessageSender] was to deliver.
 *
 * @since 1.0.0
 */
public enum class MessageOutcome {
    /**
     * It was handed over.
     *
     * @since 1.0.0
     */
    Delivered,

    /**
     * It could not be handed over now; the addon tries again later, with growing pauses.
     *
     * @since 1.0.0
     */
    Later,

    /**
     * It will never be accepted, such as one to an address that does not exist; the addon drops it.
     *
     * @since 1.0.0
     */
    Refused,
}
