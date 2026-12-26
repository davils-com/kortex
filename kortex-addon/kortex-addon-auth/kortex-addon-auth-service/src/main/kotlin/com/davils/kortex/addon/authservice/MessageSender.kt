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
 * Delivers the messages of the addon [Auth] to the users, such as by mail.
 *
 * The addon keeps every message encrypted in the database until it is handed over. A message is delivered at least
 * once: when an instance dies in between, another one sends it again. One that does not answer within a minute or
 * throws counts as [MessageOutcome.Later].
 *
 * @since 1.0.0
 */
public fun interface MessageSender {
    /**
     * Delivers a message.
     *
     * @param message the message.
     * @return what became of it.
     * @since 1.0.0
     */
    public suspend fun send(message: AuthMessage): MessageOutcome
}
