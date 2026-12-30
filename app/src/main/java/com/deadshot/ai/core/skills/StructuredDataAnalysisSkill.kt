package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.documents.OfficeArtifactEngine
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.sqrt

/**
 * Deterministic on-device CSV analysis. It never evaluates spreadsheet formulas,
 * runs arbitrary SQL, or sends source rows to a model or remote provider.
 */
class StructuredDataAnalysisSkill(
    private val profile: ProfessionalSkillProfile
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the local data analysis engine." }
        require(task.instruction.length <= MAX_TASK_CHARS) { "Data analysis request is too large." }
        val format = DATA_FORMAT.find(task.instruction)?.groupValues?.getOrNull(1)
            ?.trim()?.uppercase(Locale.ROOT) ?: "CSV"
        require(format == "CSV") { "The local structured data engine currently accepts CSV only." }
        val csv = DATA_BLOCK.find(task.instruction)?.groupValues?.getOrNull(1)
            ?: throw IllegalArgumentException("Provide the owner-supplied dataset inside DATA_BEGIN: ... DATA_END.")
        require(csv.isNotBlank()) { "The CSV dataset is empty." }
        require(csv.length <= OfficeArtifactEngine.MAX_SPREADSHEET_CSV_CHARS) {
            "CSV exceeds the parser's supported character budget."
        }
        val rows = OfficeArtifactEngine.parseCsv(csv)
        require(rows.size >= 2) { "CSV requires a header row and at least one data row." }
        require(rows.size <= OfficeArtifactEngine.MAX_SPREADSHEET_ROWS) { "CSV contains too many rows." }

        val headers = rows.first().map { it.trim() }
        require(headers.isNotEmpty() && headers.size <= OfficeArtifactEngine.MAX_SPREADSHEET_COLUMNS) {
            "CSV requires between 1 and 200 columns."
        }
        require(headers.all { it.isNotBlank() }) { "Every CSV column must have a non-empty header." }
        require(headers.map { it.lowercase(Locale.ROOT) }.distinct().size == headers.size) {
            "CSV column headers must be unique (case-insensitive)."
        }

        val dataRows = rows.drop(1)
        require(dataRows.all { it.size <= headers.size }) {
            "A CSV row contains more cells than the header. No cells were discarded."
        }
        require(dataRows.flatten().all { it.length <= OfficeArtifactEngine.MAX_CELL_CHARS }) {
            "A CSV cell exceeds the supported character limit."
        }

        val report = buildString {
            appendLine("[LOCAL CSV DATA ANALYSIS]")
            appendLine("Rows: " + dataRows.size)
            appendLine("Columns: " + headers.size)
            appendLine("Processing: on-device deterministic parser and statistics; no network or model call.")
            headers.forEachIndexed { columnIndex, header ->
                val values = dataRows.map { row -> row.getOrNull(columnIndex)?.trim().orEmpty() }
                val present = values.filter { it.isNotEmpty() }
                val numeric = present.mapNotNull { it.toBigDecimalOrNull() }
                appendLine()
                appendLine("COLUMN: " + header)
                appendLine("Non-empty: " + present.size + "; missing: " + (values.size - present.size))
                if (present.isNotEmpty() && numeric.size == present.size) {
                    appendLine("Type: numeric")
                    appendLine("Count: " + numeric.size)
                    appendLine("Min: " + format(numeric.minOrNull()!!))
                    appendLine("Max: " + format(numeric.maxOrNull()!!))
                    appendLine("Mean: " + format(mean(numeric)))
                    appendLine("Median: " + format(median(numeric)))
                    appendLine("Population standard deviation: " + standardDeviation(numeric))
                } else {
                    appendLine("Type: categorical/text")
                    val frequencies = present.groupingBy { it }.eachCount()
                        .entries.sortedWith(
                            compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
                        )
                    appendLine("Distinct values: " + frequencies.size)
                    appendLine("Top values: " + if (frequencies.isEmpty()) {
                        "none"
                    } else {
                        frequencies.take(MAX_TOP_CATEGORIES).joinToString("; ") {
                            it.key.take(MAX_CATEGORY_PREVIEW_CHARS) + " (" + it.value + ")"
                        }
                    })
                }
            }
            appendLine()
            appendLine("Integrity: every parsed data row is retained; blank cells are counted as missing; formulas are inert text.")
            appendLine("Scope: descriptive CSV analysis only; no causal inference, external database query or SQL execution.")
        }
        Result.success(report)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private fun mean(values: List<BigDecimal>): BigDecimal =
        values.fold(BigDecimal.ZERO, BigDecimal::add)
            .divide(BigDecimal.valueOf(values.size.toLong()), MathContext.DECIMAL64)

    private fun median(values: List<BigDecimal>): BigDecimal {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else sorted[middle - 1].add(sorted[middle])
            .divide(BigDecimal.valueOf(2L), MathContext.DECIMAL64)
    }

    private fun standardDeviation(values: List<BigDecimal>): String {
        val numbers = values.map { it.toDouble() }
        if (numbers.any { !it.isFinite() }) return "unavailable (values exceed floating-point range)"
        val average = numbers.average()
        if (!average.isFinite()) return "unavailable (values exceed floating-point range)"
        val variance = numbers.sumOf { value ->
            val delta = value - average
            delta * delta
        } / numbers.size.toDouble()
        if (!variance.isFinite() || variance < 0.0) {
            return "unavailable (variance exceeds floating-point range)"
        }
        return BigDecimal.valueOf(sqrt(variance))
            .setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    private fun format(value: BigDecimal): String =
        value.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private companion object {
        const val MAX_TASK_CHARS = 2_100_000
        const val MAX_TOP_CATEGORIES = 5
        const val MAX_CATEGORY_PREVIEW_CHARS = 80
        val DATA_FORMAT = Regex("(?im)^DATA_FORMAT:\\s*([A-Za-z]+)\\s*$")
        val DATA_BLOCK = Regex("(?s)DATA_BEGIN:\\s*(.*?)\\s*DATA_END")
    }
}
