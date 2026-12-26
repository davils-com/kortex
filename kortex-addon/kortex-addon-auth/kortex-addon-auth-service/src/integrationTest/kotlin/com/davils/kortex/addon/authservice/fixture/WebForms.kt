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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kortex.addon.authservice.internal.web.Wire
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.uuid.Uuid

internal const val KEY_LABEL: String = "Key"
internal const val FACTOR_NEEDED: String = "factorNeeded"
internal const val OPTIONS: String = "options"
internal const val OFFER: String = "offer"
internal const val PROOF_NEEDED: String = "proofNeeded"
internal const val CODES_FIELD: String = "recoveryCodes"
internal const val COMPANY: String = "company"
internal const val PLAN: String = "plan"
internal const val ID: String = "id"
internal const val FIELDS: String = "fields"
internal const val LOGIN: String = "login"
internal const val IDENTIFIERS: String = "identifiers"
internal const val PROVING: String = "me/proofs/factor"
internal const val PASSWORD: String = LoginBench.PHRASE
internal const val LOGINS: String = "logins"
internal const val ME: String = "me"
internal const val PHRASE_FIELD: String = "password"
internal const val STATUS: String = "status"
internal const val SIGNED_IN: String = "signedIn"
internal const val CHALLENGE: String = "challenge"
internal const val ATTEMPT: String = "attempt"
internal const val PASSKEY: String = "passkey"
internal const val LABEL: String = "label"
internal const val PHONE: String = "Phone"
internal const val CODE: String = "code"
internal const val SECRET: String = "secret"
internal const val TOKEN: String = "token"
internal const val EMAIL: String = "email"
internal const val ADDRESS: String = "miriam@example.org"
internal const val NEW_ADDRESS: String = "ada@example.org"
internal const val WRONG: String = "not the phrase at all"
internal const val NEXT: String = "another phrase for the tests"
internal const val SESSION: String = "me/session"
internal const val SESSIONS: String = "me/sessions"
internal const val TOTP: String = "me/totp"
internal const val PASSKEYS: String = "me/passkeys"
internal const val PROOF: String = "me/proofs/password"
internal const val FACTOR: String = "logins/factor"
internal const val REGISTRATIONS: String = "registrations"
internal const val RESETS: String = "password/resets"
internal const val PROOFS: String = "me/proofs"
internal const val RECOVERY: String = "me/recovery-codes"
internal const val UNKNOWN_TICKET: String = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
internal const val MANY_KEYS: Int = 20
internal const val CONFLICT: Int = 409
internal const val ATTEMPTS: Int = 12
internal const val BROWSERS: Int = 3
internal const val CODES: Int = 10
internal const val OK: Int = 200
internal const val ACCEPTED: Int = 202
internal const val DONE: Int = 204
internal const val INVALID: Int = 400
internal const val REFUSED: Int = 401
internal const val FORBIDDEN: Int = 403
internal const val MISSING: Int = 404
internal const val THROTTLED: Int = 429

internal fun sent(vararg fields: Pair<String, String>): JsonObject =
    JsonObject(fields.toMap().mapValues { (_, value) -> JsonPrimitive(value) })

internal fun credentials(password: String = PASSWORD, name: String = LoginBench.NAME): JsonObject =
    sent("name" to name, PHRASE_FIELD to password)

internal fun with(fields: JsonObject, name: String, value: JsonObject): JsonObject =
    JsonObject(fields + (name to value))

internal fun JsonObject.told(name: String): String = getValue(name).jsonPrimitive.content

internal fun Answer.part(name: String): JsonObject = body.getValue(name).jsonObject

internal fun Answer.shouldBeSignedIn() {
    text(STATUS) shouldBe SIGNED_IN
}

internal suspend fun Browser.signIn(password: String = PASSWORD): Answer = post(LOGINS, credentials(password))

internal suspend fun WebBench.signedIn(): Browser {
    val browser = browser()
    browser.signIn().shouldBeSignedIn()
    return browser
}

internal suspend fun assertion(key: SoftKey, options: JsonObject, user: Uuid? = null): JsonObject {
    val signed = key.sign(checkNotNull(Wire.bytes(options.told(CHALLENGE))), user = user)
    val fields = sent(
        "clientDataJSON" to Wire.text(signed.clientData),
        "authenticatorData" to Wire.text(signed.authenticatorData),
        "signature" to Wire.text(signed.signature),
    )
    val handle = signed.user?.let(Wire::text)
    val response = JsonObject(fields + listOfNotNull(handle).associate { text -> "userHandle" to JsonPrimitive(text) })
    return with(fields = sent(ID to Wire.text(signed.credential)), name = "response", value = response)
}

internal suspend fun creation(key: SoftKey, options: JsonObject): JsonObject {
    val created = key.create(checkNotNull(Wire.bytes(options.told(CHALLENGE))))
    val response = sent(
        "clientDataJSON" to Wire.text(created.clientData),
        "attestationObject" to Wire.text(created.attestation),
    )
    return with(fields = sent(ID to Wire.text(key.credential)), name = "response", value = response)
}

internal suspend fun Browser.addPasskey(key: SoftKey): Answer {
    val offer = post(PASSKEYS)
    if (offer.status != OK) return offer
    val named = sent(OFFER to offer.text(OFFER), LABEL to KEY_LABEL)
    val made = creation(key, offer.part(OPTIONS))
    return post("$PASSKEYS/confirmation", with(fields = named, name = PASSKEY, value = made))
}
