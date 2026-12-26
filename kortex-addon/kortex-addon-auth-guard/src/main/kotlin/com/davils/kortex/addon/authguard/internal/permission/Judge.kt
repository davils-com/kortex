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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kortex.addon.authguard.AuthCaller
import com.davils.kortex.addon.authguard.internal.change.Watch
import com.davils.kortex.addon.authguard.internal.token.Permits
import com.davils.kortex.addon.authguard.permission.Attribute
import com.davils.kortex.addon.authguard.permission.Decision
import com.davils.kortex.addon.authguard.permission.DecisionReason
import com.davils.kortex.addon.authguard.permission.PermissionCatalog
import com.davils.kortex.addon.authguard.permission.PermissionDescription
import com.davils.kortex.addon.authguard.permission.Resource
import kotlin.time.Clock
import kotlin.time.Duration

internal class Judge(
    val catalog: PermissionCatalog,
    private val book: RightsBook,
    private val watch: Watch,
    private val clock: Clock,
    private val criticalOutage: Duration,
) {
    suspend fun early(permission: String, caller: AuthCaller, address: IpAddress?): Decision {
        val described = catalog.permissions[permission]
        val isEarly = described != null && (described.resource != null || described.attributes.isNotEmpty())
        val question = questionOf(
            permission = permission,
            caller = caller,
            address = address,
            isEarly = isEarly,
            isTyped = described?.resource != null,
        )
        return refusalOf(described, permission, caller) ?: decided(caller, question)
    }

    suspend fun decide(
        permission: String,
        caller: AuthCaller,
        address: IpAddress?,
        resource: Resource?,
        attributes: Map<String, Attribute>,
    ): Decision {
        val described = catalog.permissions[permission]
        val known = described?.run { this.attributes }.orEmpty()
        val areKnown = attributes.all { (name, value) -> known[name] == value.kind }
        val isFitting = areKnown && described?.resource == resource?.type
        val undeclared = Decision(permission, DecisionReason.Undeclared).takeUnless { isFitting }
        val question = Question(
            permission = permission,
            subject = caller.subject,
            at = clock.now(),
            isTyped = resource != null,
            resource = resource,
            attributes = attributes,
            address = address,
            assurance = caller.assurance,
            authenticatedAt = caller.authenticatedAt,
        )
        return undeclared ?: refusalOf(described, permission, caller) ?: decided(caller, question)
    }

    private fun questionOf(
        permission: String,
        caller: AuthCaller,
        address: IpAddress?,
        isEarly: Boolean,
        isTyped: Boolean,
    ): Question = Question(
        permission = permission,
        subject = caller.subject,
        at = clock.now(),
        isTyped = isTyped,
        isEarly = isEarly,
        address = address,
        assurance = caller.assurance,
        authenticatedAt = caller.authenticatedAt,
    )

    private fun refusalOf(described: PermissionDescription?, permission: String, caller: AuthCaller): Decision? {
        val isCovered = Permits.missing(scopes = caller.scopes, demanded = setOf(permission)).isEmpty()
        val isLate = described?.isCritical == true && !watch.isWithin(criticalOutage)
        val reason = DecisionReason.Undeclared.takeIf { described == null }
            ?: DecisionReason.OutOfScope.takeUnless { isCovered }
            ?: DecisionReason.Unavailable.takeIf { isLate }
        return reason?.let { found -> Decision(permission, found) }
    }

    private suspend fun decided(caller: AuthCaller, question: Question): Decision {
        val policy = book.policyOf(caller.tenant)
        val subject = Subject.of(tenant = caller.tenant, id = caller.subject, isUser = caller.isUser)
        val rights = policy?.let { book.rightsOf(subject) }
        if (policy == null || rights == null) return Decision(question.permission, DecisionReason.Unavailable)
        return Evaluator(policy).decide(rights.grants, question)
    }
}
