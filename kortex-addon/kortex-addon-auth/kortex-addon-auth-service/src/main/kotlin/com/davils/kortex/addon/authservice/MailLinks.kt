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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.serialization.Serializable
import kotlin.reflect.KProperty0

/**
 * The pages of the frontend a mail leads to.
 *
 * Every link is an `https` address with the placeholder `{token}`, and with `{tenant}` where the frontend needs the
 * short name of the tenant. Put the token behind a `#`, so that neither a proxy nor the page a user goes to next ever
 * sees it: `https://app.example.org/verify#token={token}`.
 *
 * Immutable and thread-safe.
 *
 * @property verify the page that confirms an address.
 * @property reset the page that sets a new password.
 * @property invite the page that registers an invited user.
 * @since 1.0.0
 */
@Serializable
public class MailLinks(
    public val verify: String = "",
    public val reset: String = "",
    public val invite: String = "",
) : Validatable {
    internal val all: List<String> get() = listOf(verify, reset, invite)

    internal fun of(kind: MessageKind): String? = when (kind) {
        MessageKind.VerifyAddress -> verify

        MessageKind.ResetPassword -> reset

        MessageKind.Invitation -> invite

        MessageKind.AlreadyRegistered,
        MessageKind.PasswordChanged,
        MessageKind.NewDevice,
        MessageKind.FactorAdded,
        MessageKind.FactorRemoved,
        -> null
    }

    /**
     * Requires every link to be `https` and to have a place for the token.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        listOf(::verify, ::reset, ::invite).forEach { property -> link(property) }
    }

    /**
     * Compares the links.
     *
     * @param other the other object.
     * @return `true` if [other] is the same links.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is MailLinks && all == other.all

    /**
     * Hashes the links.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = all.hashCode()

    /**
     * Shows the links.
     *
     * @return the links as text.
     * @since 1.0.0
     */
    override fun toString(): String = "MailLinks(verify=$verify, reset=$reset, invite=$invite)"

    private fun ValidationScope.link(property: KProperty0<String>) {
        if (isLink(property.get())) return
        fail(property, "must be an https address with $TOKEN", ViolationCodes.INVALID_LINK)
    }

    internal companion object {
        const val TOKEN: String = "{token}"
        const val TENANT: String = "{tenant}"
        private const val SECURE: String = "https://"

        fun isLink(link: String): Boolean {
            val isPlain = link.none { character -> character.isWhitespace() || character.isISOControl() }
            return isPlain && link.startsWith(SECURE) && TOKEN in link
        }
    }
}
