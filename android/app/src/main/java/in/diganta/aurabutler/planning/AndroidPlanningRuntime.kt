package `in`.diganta.aurabutler.planning

import android.content.Context
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.intelligence.ReasoningEngine
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.model.ButlerAction

/**
 * Android production composition root for durable planning.
 *
 * Construct this object on Dispatchers.IO because repository initialization
 * restores encrypted SQLite checkpoints. A single instance is owned by the
 * ButlerViewModel and its planner is never recreated between approval events.
 */
class AndroidPlanningRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val toolRegistry = ReasoningEngine.ToolRegistry()
    private val reasoningEngine = ReasoningEngine(
        aiProvider = HybridAiProvider(modelRoutingKeyStore = ModelRoutingKeyStore(appContext)),
        toolRegistry = toolRegistry
    )
    private val planStore = PlanStore(
        persistence = EncryptedPlanStorePersistence(appContext)
    )

    val planner = TaskPlanner(
        reasoningEngine = reasoningEngine,
        toolRegistry = toolRegistry,
        planStore = planStore,
        executor = ProductionTaskExecutor(
            reasoningEngine = reasoningEngine
        )
    )

    fun getPlan(planId: String): TaskPlanner.Plan? {
        planStore.reload()
        return planStore.get(planId)
    }

    fun getPlans(): List<TaskPlanner.Plan> {
        planStore.reload()
        return planStore.getAll()
    }

    /**
     * Resume a paused plan after an approval action has been executed.
     * Called from ButlerViewModel.approveAction / rejectAction after the
     * ActionExecutor has returned a terminal result.
     */
    fun resumeAfterApproval(
        action: ButlerAction,
        approved: Boolean,
        detail: String
    ): Boolean {
        // The plan ID and task ID are embedded in the action payload by ProductionTaskExecutor
        val planId = action.payload[ProductionTaskExecutor.PLAN_ID_ARGUMENT]
        val taskId = action.payload[ProductionTaskExecutor.TASK_ID_ARGUMENT]
        if (planId == null || taskId == null) return false
        
        return planner.resolveApproval(
            planId = planId,
            taskId = taskId,
            actionId = action.id,
            approved = approved,
            executionDetail = detail
        )
    }

    fun close() {
        planner.close()
    }
}
