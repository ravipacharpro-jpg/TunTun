// Adapted from joungminsung/OpenPhoneUse (MIT License).
// Copyright (c) 2026 joungminsung and contributors.
// SPDX-License-Identifier: MIT
package ai.onecore.core.orchestrator.agent

import ai.onecore.core.orchestrator.agent.RiskCategory

interface UserGate {
    suspend fun confirm(category: RiskCategory, summary: String): Boolean
    suspend fun ask(question: String, options: List<String>): String

    /** Returns once the user presses the done button. */
    suspend fun handToUser(reason: String)
}
