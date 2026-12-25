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

package com.davils.kortex.core.extension

/**
 * An addon throws it in its `start` to say why the service cannot run, such as that etcd refuses the service.
 *
 * Kaddon keeps only the class of what an addon throws, because a message may hold a secret. This one promises that
 * [reason] holds none, so [explained] shows it in the log and `launch` in the text of its exit.
 *
 * @param reason why the addon cannot start, without a secret and without the text of a peer.
 * @param cause what led to it, if anything.
 * @since 1.0.0
 */
public class StartRefusedException(reason: String, cause: Throwable? = null) : IllegalStateException(reason, cause) {
    /**
     * Why the addon cannot start, without a secret and without the text of a peer.
     *
     * @since 1.0.0
     */
    public val reason: String get() = message.orEmpty()
}
