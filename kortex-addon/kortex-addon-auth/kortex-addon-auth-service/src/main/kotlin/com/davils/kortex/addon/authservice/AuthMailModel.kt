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
import com.davils.kortex.addon.authservice.internal.configuration.address
import com.davils.kortex.addon.authservice.internal.configuration.bounded
import com.davils.kortex.addon.authservice.internal.configuration.domain
import com.davils.kortex.addon.authservice.internal.configuration.host
import com.davils.kortex.addon.authservice.internal.configuration.shown
import com.davils.kortex.core.configuration.TlsMaterial
import kotlinx.serialization.Serializable

/**
 * The server that sends the mails to the users, and what the mails link to.
 *
 * Immutable and thread-safe.
 *
 * @property host the name of the server.
 * @property port the port of the server.
 * @property encryption how the connection is protected.
 * @property tls the anchors the server is verified with, and a certificate if it asks for one.
 * @property heloName the name the service gives itself towards the server.
 * @property user the user at the server; none if it asks for none.
 * @property passwordFile the name of a file of the directory `--secrets` with the password of [user], read again when
 * it changes.
 * @property sender the address the mails come from.
 * @property senderName the name next to [sender].
 * @property links the pages of the frontend the mails link to.
 * @since 1.0.0
 */
@Serializable
public class AuthMailModel(
    public val host: String = "",
    public val port: Int = Limits.SUBMISSION_PORT,
    public val encryption: MailEncryption = MailEncryption.StartTls,
    public val tls: TlsMaterial = TlsMaterial(),
    public val heloName: String = "localhost",
    public val user: String? = null,
    public val passwordFile: String? = null,
    public val sender: String = "",
    public val senderName: String? = null,
    public val links: MailLinks = MailLinks(),
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            host,
            port,
            encryption,
            tls,
            heloName,
            user,
            passwordFile,
            sender,
            senderName,
            links,
        )

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        host(::host, host)
        bounded(::port, port, 1..Limits.MAX_PORT)
        domain(::heloName, heloName)
        address(::sender, sender)
        val given = listOfNotNull(user, passwordFile)
        if (given.size == 1) fail(::passwordFile, "belongs to a user, who needs it", ViolationCodes.MISSING_PASSWORD)
        within(::links) { with(links) { validate() } }
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthMailModel && facts == other.facts

    /**
     * Hashes the values.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the values.
     *
     * @return the model as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "AuthMailModel(host=${shown(host)}, port=$port, encryption=$encryption, tls=$tls, " +
            "heloName=${shown(heloName)}, user=${shown(user)}, passwordFile=${shown(passwordFile)}, " +
            "sender=${shown(sender)}, senderName=${shown(senderName)}, links=$links)"
}
