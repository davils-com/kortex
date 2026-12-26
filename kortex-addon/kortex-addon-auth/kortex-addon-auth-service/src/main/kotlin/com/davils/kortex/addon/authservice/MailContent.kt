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
 * What a mail to a user says.
 *
 * Immutable and thread-safe.
 *
 * @property subject the subject.
 * @property text the content as plain text.
 * @property html the content as HTML, or `null` for a mail of plain text only. Nothing escapes it: a [MailTemplate]
 * that puts the name of a tenant into it has to escape that.
 * @since 1.0.0
 */
public class MailContent(public val subject: String, public val text: String, public val html: String? = null) {
    /**
     * Shows the subject, never the content, which can hold a token.
     *
     * @return the content as text.
     * @since 1.0.0
     */
    override fun toString(): String = "MailContent($subject)"
}
