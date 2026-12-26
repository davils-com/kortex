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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.principal.requirePrincipal
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.krypt.core.SecretText
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant

internal class Visit(val desk: Outcome<Desk, Refusal>, val origin: Origin, val at: Instant) :
    AbstractCoroutineContextElement(Visit) {
    private val written: MutableStateFlow<List<String>> = MutableStateFlow(emptyList())

    val cookies: List<String> get() = written.value

    suspend fun session(): Session = Sitting.sessionOf(requirePrincipal())

    fun signedIn(result: LoginResult.SignedIn) {
        write(Cookies.session(result.token))
        result.device?.let { device -> remember(device) }
    }

    fun remember(device: SecretText) {
        write(Cookies.device(device))
    }

    fun signedOut() {
        write(Cookies.noSession)
    }

    private fun write(cookie: String) {
        written.update { cookies -> cookies + cookie }
    }

    companion object Key : CoroutineContext.Key<Visit>
}

internal suspend fun currentVisit(): Visit =
    checkNotNull(currentCoroutineContext()[Visit]) { "The call did not come through the routes of the addon" }
