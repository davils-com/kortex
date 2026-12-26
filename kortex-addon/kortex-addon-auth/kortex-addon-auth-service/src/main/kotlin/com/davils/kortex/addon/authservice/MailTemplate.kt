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
 * Writes the mails of the addon [Auth], such as in the language of the users and the look of the company.
 *
 * @since 1.0.0
 */
public fun interface MailTemplate {
    /**
     * Writes a mail.
     *
     * @param message the message.
     * @param link the page of the frontend the user follows with the token already in it, or `null` for a message
     * without one.
     * @return what the mail says.
     * @since 1.0.0
     */
    public suspend fun write(message: AuthMessage, link: String?): MailContent
}
