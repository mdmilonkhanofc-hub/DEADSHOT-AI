package com.deadshot.ai.core.workflow

/**
 * Keeps owner-supplied structured data out of model-planner context. The host
 * attaches the original CSV only to the registered deterministic local engine.
 */
internal class PreparedLocalDatasetCommand private constructor(
    val plannerSafeCommand: String,
    val hostSafeCommandContext: String,
    private val csv: String?,
    private val format: String
) {
    fun bind(plan: WorkflowPlan): WorkflowPlan {
        val source = csv ?: return plan
        return plan.copy(
            steps = plan.steps.map { step ->
                if (step.skillId == LOCAL_ANALYSIS_SKILL_ID) {
                    step.copy(
                        instruction = "DATA_FORMAT: " + format +
                            "\nDATA_BEGIN:\n" + source + "\nDATA_END"
                    )
                } else step
            }
        )
    }

    companion object {
        private const val LOCAL_ANALYSIS_SKILL_ID = "advanced_data_analysis_engine"
        private const val MAX_CSV_CHARS = 2_000_000
        private val DATA_BEGIN = Regex("(?i)DATA_BEGIN:")
        private val DATA_END = Regex("(?i)DATA_END")
        private val DATA_BLOCK = Regex("(?is)DATA_BEGIN:\\s*(.*?)(?:\\s*DATA_END)")
        private val DATA_CONTEXT = Regex("(?is)DATA_BEGIN:.*?(?:DATA_END|$)")
        private val DATA_FORMAT = Regex("(?im)^DATA_FORMAT:\\s*([A-Za-z]+)\\s*$")

        fun prepare(command: String): PreparedLocalDatasetCommand {
            val beginCount = DATA_BEGIN.findAll(command).count()
            val endCount = DATA_END.findAll(command).count()
            require(
                (beginCount == 0 && endCount == 0) ||
                    (beginCount == 1 && endCount == 1)
            ) {
                "Malformed or repeated local dataset block. No planner/provider request was sent."
            }
            val match = DATA_BLOCK.find(command)
            val csv = match?.groupValues?.getOrNull(1)
            require(csv == null || csv.isNotBlank()) { "The owner-supplied CSV dataset is empty." }
            require(csv == null || csv.length <= MAX_CSV_CHARS) {
                "The owner-supplied CSV exceeds the supported 2,000,000-character processing budget."
            }
            val formats = DATA_FORMAT.findAll(command).toList()
            require(formats.size <= 1) { "DATA_FORMAT must be specified at most once." }
            val format = formats.singleOrNull()?.groupValues?.getOrNull(1)?.uppercase() ?: "CSV"
            val safe = redactContext(command)
            return PreparedLocalDatasetCommand(
                plannerSafeCommand = safe,
                hostSafeCommandContext = safe,
                csv = csv,
                format = format
            )
        }

        fun redactContext(value: String): String =
            DATA_CONTEXT.replace(value) {
                "[OWNER-SUPPLIED LOCAL DATASET REDACTED FROM MODEL CONTEXT; HOST ATTACHES IT ONLY TO THE LOCAL ANALYSIS ENGINE]"
            }
    }
}
