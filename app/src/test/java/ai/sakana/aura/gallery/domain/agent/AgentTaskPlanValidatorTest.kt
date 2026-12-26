package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTaskPlanValidatorTest {
    @Test
    fun sequential_plan_derives_dependencies_risk_postcondition_and_idempotency() {
        val plan = AgentTaskPlanValidator.sequential(
            "operation-123",
            listOf(
                AgentTaskStepDraft("step-1", "search_media", mapOf("query" to "family")),
                AgentTaskStepDraft("step-2", "open_settings", emptyMap()),
            ),
        )

        val result = AgentTaskPlanValidator.validate(plan) as AgentTaskPlanValidation.Valid
        assertEquals(listOf("step-1", "step-2"), result.plan.steps.map { it.stepId })
        assertEquals(listOf("step-1"), result.plan.steps[1].dependsOnStepIds)
        assertEquals(AgentRiskClass.READ_ONLY, result.plan.steps[0].riskTier)
        assertEquals(AgentCapabilityRegistry.require("search_media").postcondition, result.plan.steps[0].postcondition)
        assertEquals("step-1", result.plan.steps[0].idempotencyKey)
        assertEquals(64, result.plan.steps[0].argumentsSha256.length)
        assertTrue(AgentTaskPrecondition.EXACT_APPROVED_PROPOSAL in result.plan.steps[0].requiredPreconditions)
    }

    @Test
    fun invalid_later_step_rejects_the_whole_plan_before_any_dispatch() {
        val plan = AgentTaskPlanValidator.sequential(
            "operation-124",
            listOf(
                AgentTaskStepDraft("step-1", "refresh_library", emptyMap()),
                AgentTaskStepDraft("step-2", "refresh_library", mapOf("unapproved" to "value")),
            ),
        )

        val result = AgentTaskPlanValidator.validate(plan)
        assertTrue(result is AgentTaskPlanValidation.Rejected)
        assertEquals("step-2", (result as AgentTaskPlanValidation.Rejected).failedStepId)
    }

    @Test
    fun unknown_capabilities_and_invalid_arguments_fail_closed() {
        val unknown = AgentTaskPlanValidator.validate(
            AgentTaskPlan("operation-125", listOf(AgentTaskStepDraft("step-1", "raw_http", emptyMap()))),
        )
        val invalid = AgentTaskPlanValidator.validate(
            AgentTaskPlan("operation-126", listOf(AgentTaskStepDraft("step-1", "navigate", mapOf("screen" to "shell")))),
        )

        assertTrue(unknown is AgentTaskPlanValidation.Rejected)
        assertTrue(invalid is AgentTaskPlanValidation.Rejected)
    }

    @Test
    fun dependency_graph_is_sorted_stably_and_unknown_edges_are_rejected() {
        val result = AgentTaskPlanValidator.validate(
            AgentTaskPlan(
                "operation-127",
                listOf(
                    AgentTaskStepDraft("second", "open_settings", emptyMap(), listOf("first")),
                    AgentTaskStepDraft("first", "refresh_library", emptyMap()),
                    AgentTaskStepDraft("independent", "find_continuation_shots", emptyMap()),
                ),
            ),
        ) as AgentTaskPlanValidation.Valid

        assertEquals(listOf("first", "independent", "second"), result.plan.steps.map { it.stepId })

        val missing = AgentTaskPlanValidator.validate(
            AgentTaskPlan(
                "operation-128",
                listOf(AgentTaskStepDraft("step-1", "open_settings", emptyMap(), listOf("not-present"))),
            ),
        )
        assertTrue(missing is AgentTaskPlanValidation.Rejected)
    }

    @Test
    fun dependency_cycles_and_duplicate_step_ids_are_rejected() {
        val cycle = AgentTaskPlanValidator.validate(
            AgentTaskPlan(
                "operation-129",
                listOf(
                    AgentTaskStepDraft("one", "open_settings", emptyMap(), listOf("two")),
                    AgentTaskStepDraft("two", "refresh_library", emptyMap(), listOf("one")),
                ),
            ),
        )
        val duplicate = AgentTaskPlanValidator.validate(
            AgentTaskPlan(
                "operation-130",
                listOf(
                    AgentTaskStepDraft("same", "open_settings", emptyMap()),
                    AgentTaskStepDraft("same", "refresh_library", emptyMap()),
                ),
            ),
        )

        assertTrue(cycle is AgentTaskPlanValidation.Rejected)
        assertTrue(duplicate is AgentTaskPlanValidation.Rejected)
    }

    @Test
    fun argument_hash_is_order_independent_and_does_not_store_the_source_values() {
        val first = AgentTaskPlanValidator.validate(
            AgentTaskPlan(
                "operation-131",
                listOf(AgentTaskStepDraft("step", "search_media", mapOf("query" to "private portrait", "media_type" to "photo"))),
            ),
        ) as AgentTaskPlanValidation.Valid
        val reordered = AgentTaskPlanValidator.validate(
            AgentTaskPlan(
                "operation-132",
                listOf(AgentTaskStepDraft("step", "search_media", linkedMapOf("media_type" to "photo", "query" to "private portrait"))),
            ),
        ) as AgentTaskPlanValidation.Valid

        assertEquals(first.plan.steps.single().argumentsSha256, reordered.plan.steps.single().argumentsSha256)
        assertFalse(first.plan.steps.single().argumentsSha256.contains("private"))
    }

    @Test
    fun plans_are_bounded_to_the_room_outcome_ledger_step_limit() {
        val drafts = (0..AgentTaskPlanValidator.MAX_STEPS).map { index ->
            AgentTaskStepDraft("step-$index", "open_settings", emptyMap())
        }
        val result = AgentTaskPlanValidator.validate(AgentTaskPlanValidator.sequential("operation-133", drafts))

        assertTrue(result is AgentTaskPlanValidation.Rejected)
    }
}
