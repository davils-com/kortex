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

package com.davils.kortex.controlplane.authority.internal

import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.controlplane.authority.AuthorityEvent

private const val TOKEN: String = "token"
private const val SUBJECT: String = "subject"
private const val BY: String = "by"
private const val ENTRIES: String = "entries"
private const val UNREADABLE: String = "unreadable"
private const val REASON: String = "reason"
private const val LIMIT: String = "limit"
private const val NOT_AFTER: String = "notAfter"
private const val ATTEMPT: String = "attempt"
private const val REMAINING: String = "remaining"
private const val ITSELF: String = "the authority itself"

internal fun Logger.log(event: AuthorityEvent) {
    when (event) {
        is AuthorityEvent.JoinTokenCreated -> {
            info {
                field(name = TOKEN, value = event.id)
                field(name = SUBJECT, value = event.subject.text)
                field(name = BY, value = event.by ?: ITSELF)
                "A join token was handed out"
            }
        }

        is AuthorityEvent.CertificateLimitReached -> {
            warn {
                field(name = SUBJECT, value = event.subject.text)
                field(name = LIMIT, value = event.limit.toString())
                "A service holds as many valid certificates as it may, no further one is issued"
            }
        }

        is AuthorityEvent.RevocationListPublished -> {
            logPublished(event)
        }

        is AuthorityEvent.RevocationListFailed -> {
            logFailed(event)
        }

        is AuthorityEvent.OwnCertificateRenewed -> {
            info {
                field(name = NOT_AFTER, value = event.notAfter.toString())
                "The authority renewed its own certificate"
            }
        }

        is AuthorityEvent.OwnCertificateRenewalFailed -> {
            warn {
                field(name = ATTEMPT, value = event.attempt.toString())
                field(name = REMAINING, value = event.remaining.toString())
                "The authority could not renew its own certificate"
            }
        }

        is AuthorityEvent.OwnCertificateExpired -> {
            error {
                field(name = NOT_AFTER, value = event.notAfter.toString())
                "The own certificate of the authority expired"
            }
        }
    }
}

private fun Logger.logPublished(event: AuthorityEvent.RevocationListPublished) {
    if (event.unreadable > 0) {
        warn {
            field(name = UNREADABLE, value = event.unreadable.toString())
            "The authority keeps revocations it cannot read"
        }
    }
    info {
        field(name = ENTRIES, value = event.entries.toString())
        field(name = NOT_AFTER, value = event.expiresAt.toString())
        "The authority published a revocation list"
    }
}

private fun Logger.logFailed(event: AuthorityEvent.RevocationListFailed) {
    error {
        field(name = REASON, value = event.reason)
        field(name = ATTEMPT, value = event.attempt.toString())
        "The authority could not publish a revocation list"
    }
}

internal fun reportOf(events: EventBus, logger: Logger): (AuthorityEvent) -> Unit {
    val emitter = Emitter(events, AuthorityEvent.TOPIC)
    return { event -> if (!emitter.send(event)) logger.log(event) }
}
