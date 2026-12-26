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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.internal.configuration.isWritten
import kotlin.time.Duration
import kotlin.uuid.Uuid

private const val LONGEST_REASON: Int = 1_000
private const val ASSIGNED: String = "assignment.add"
private const val DECIDED: String = "assignment.decide"
private const val REVOKED: String = "assignment.end"
private const val ACTIVATED: String = "assignment.emergency"

internal class AssignmentChanges(private val desk: AdminDesk, private val alarm: (String) -> Unit) {
    suspend fun add(operator: Operator, wanted: NewAssignment): Outcome<Assignment, PermissionRefusal> =
        desk.changed(operator) { turn ->
            val refusal = AssignmentChecks(turn).refusal(wanted)
            val isPending = turn.book.isApprovalRequired(wanted.grant.role)
            val assignment = Assignment(
                id = turn.nextId(),
                subject = wanted.subject,
                kind = wanted.kind,
                state = stateOf(isPending),
                grant = wanted.grant,
                reason = wanted.reason,
                author = "${operator.subject}",
                at = turn.at,
            )
            answered(refusal) { stored(turn = turn, assignment = assignment, action = ASSIGNED) }
        }

    suspend fun decide(operator: Operator, id: Uuid, isApproved: Boolean): Outcome<Assignment, PermissionRefusal> =
        desk.changed(operator) { turn ->
            decided(turn = turn, pending = turn.assignments.find(id), isApproved = isApproved)
        }

    suspend fun end(operator: Operator, id: Uuid): Outcome<Assignment, PermissionRefusal> =
        desk.changed(operator) { turn ->
            ended(turn, turn.assignments.find(id))
        }

    suspend fun activate(
        operator: Operator,
        id: Uuid,
        reason: String,
        lifetime: Duration,
    ): Outcome<Assignment, PermissionRefusal> = desk.changed(operator) { turn ->
        val held = turn.assignments.heldBy(operator.subject, turn.at)
        val eligible = held.firstOrNull { found -> found.id == id && isEligible(found, turn) }
        activated(turn = turn, eligible = eligible, reason = reason, lifetime = lifetime)
    }

    private suspend fun decided(
        turn: PermissionTurn,
        pending: Assignment?,
        isApproved: Boolean,
    ): Outcome<Assignment, PermissionRefusal> {
        if (pending?.state != AssignmentState.Pending) return missing()
        val state = AssignmentState.Active.takeIf { isApproved } ?: AssignmentState.Refused
        return answered(undecidable(turn, pending, isApproved)) {
            moved(turn = turn, assignment = pending, state = state, action = DECIDED)
        }
    }

    private suspend fun ended(turn: PermissionTurn, found: Assignment?): Outcome<Assignment, PermissionRefusal> {
        if (found == null || found.state !in open) return missing()
        return answered(endless(turn, found)) {
            moved(turn = turn, assignment = found, state = AssignmentState.Ended, action = REVOKED)
        }
    }

    private suspend fun activated(
        turn: PermissionTurn,
        eligible: Assignment?,
        reason: String,
        lifetime: Duration,
    ): Outcome<Assignment, PermissionRefusal> {
        if (eligible == null) return missing()
        val refusal = inactive(turn = turn, found = eligible, reason = reason, lifetime = lifetime)
        return answered(refusal) {
            val ends = listOfNotNull(eligible.grant.end, turn.at + lifetime)
            val active = Assignment(
                id = turn.nextId(),
                subject = turn.operator.subject,
                kind = AssignmentKind.Emergency,
                state = AssignmentState.Active,
                grant = eligible.grant.copy(begin = turn.at, end = ends.min()),
                reason = reason,
                author = authorOf(turn),
                at = turn.at,
            )
            val stored = stored(turn = turn, assignment = active, action = ACTIVATED)
            alarm("${turn.owner}")
            stored
        }
    }

    private suspend fun undecidable(turn: PermissionTurn, found: Assignment, isApproved: Boolean): PermissionRefusal? {
        val checks = AssignmentChecks(turn)
        val isAuthor = found.author == authorOf(turn)
        val isOwn = turn.isOwn(found.subject) || isAuthor
        val basic = turn.refusal(AdminPermissions.ASSIGNMENTS_WRITE, found.grant)
            ?: PermissionRefusal(PermissionProblem.Own).takeIf { isOwn && isApproved }
        if (!isApproved || basic != null) return basic
        val isKnown = checks.isKnown(found.subject) && found.grant.role in turn.book.names
        return PermissionRefusal(PermissionProblem.Unknown).takeIf { !isKnown } ?: checks.beyond(found.grant)
    }

    private suspend fun endless(turn: PermissionTurn, found: Assignment): PermissionRefusal? {
        val isStanding = found.state == AssignmentState.Active && found.kind == AssignmentKind.Standing
        val isOwner = found.grant.role == PlatformRoles.OWNER && isWhole(found.grant)
        val isLast = isOwner && isStanding && turn.assignments.owners(except = found.id) == 0
        return turn.refusal(AdminPermissions.ASSIGNMENTS_WRITE, found.grant)
            ?: AssignmentChecks(turn).beyondTaking(found.grant)
            ?: PermissionRefusal(PermissionProblem.LastOwner).takeIf { isLast }
    }

    private fun inactive(
        turn: PermissionTurn,
        found: Assignment,
        reason: String,
        lifetime: Duration,
    ): PermissionRefusal? {
        val isReasoned = isWritten(reason, LONGEST_REASON)
        val isShort = lifetime.isPositive() && lifetime <= turn.book.emergencyOf(found.grant.role)
        val broken = mapOf("reason" to isReasoned, "lifetime" to isShort).filterValues { isGood -> !isGood }
        val isStrong = turn.operator.assurance.satisfies(Assurance.Multiple)
        return PermissionRefusal(PermissionProblem.Weak).takeIf { !isStrong }
            ?: PermissionRefusal(PermissionProblem.Invalid, broken.keys.toList()).takeIf { broken.isNotEmpty() }
    }

    private suspend fun stored(turn: PermissionTurn, assignment: Assignment, action: String): Assignment {
        turn.assignments.add(assignment)
        turn.record(action = action, outcome = assignment.state.stored, details = detailsOf(assignment))
        return assignment
    }

    private suspend fun moved(
        turn: PermissionTurn,
        assignment: Assignment,
        state: AssignmentState,
        action: String,
    ): Assignment {
        val decider = authorOf(turn)
        turn.assignments.decide(id = assignment.id, state = state, decider = decider, at = turn.at)
        turn.record(action = action, outcome = state.stored, details = detailsOf(assignment))
        return assignment.copy(state = state, decider = decider)
    }

    private fun detailsOf(assignment: Assignment): Map<String, String> = mapOf(
        "assignment" to "${assignment.id}",
        "subject" to "${assignment.subject}",
        "role" to assignment.grant.role,
        "kind" to assignment.kind.stored,
        "reason" to assignment.reason,
    )

    private fun isEligible(found: Assignment, turn: PermissionTurn): Boolean =
        found.grant.isBegunAt(turn.at) && found.kind == AssignmentKind.Eligible && found.state == AssignmentState.Active

    private fun stateOf(isPending: Boolean): AssignmentState =
        AssignmentState.Pending.takeIf { isPending } ?: AssignmentState.Active

    private fun isWhole(grant: AgentsRoleGrant): Boolean =
        listOf(grant.unit, grant.type, grant.end).all { limit -> limit == null }

    private fun authorOf(turn: PermissionTurn): String = "${turn.operator.subject}"

    private fun missing(): Outcome<Assignment, PermissionRefusal> =
        Outcome.Failure(PermissionRefusal(PermissionProblem.Unknown))

    private companion object {
        private val open: Set<AssignmentState> = setOf(AssignmentState.Pending, AssignmentState.Active)
    }
}
