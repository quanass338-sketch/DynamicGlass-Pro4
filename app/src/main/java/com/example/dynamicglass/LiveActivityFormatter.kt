package com.example.dynamicglass

import com.example.dynamicglass.activity.FoodDeliveryActivityAdapter
import com.example.dynamicglass.activity.LiveActivityAdapter
import com.example.dynamicglass.activity.NavigationActivityAdapter
import com.example.dynamicglass.activity.RideActivityAdapter

/**
 * Converts allowlisted app accessibility labels into a small, app-specific
 * activity state. Provider-specific stage parsing lives in activity adapters.
 */
data class LiveActivityPresentation(
    val category: String,
    val stage: String,
    val detail: String,
    val compactLabel: String
)

object LiveActivityFormatter {
    private val adapters: List<LiveActivityAdapter> = listOf(
        FoodDeliveryActivityAdapter,
        RideActivityAdapter,
        NavigationActivityAdapter
    )

    /** Stable identity for one activity session; changing status text must not replay its entry animation. */
    fun animationIdentity(snapshot: LiveActivityStore.Snapshot?): String? =
        snapshot?.let { "${it.packageName}|${it.category}" }

    fun format(snapshot: LiveActivityStore.Snapshot?): LiveActivityPresentation? {
        snapshot ?: return null
        val raw = snapshot.text.replace(Regex("\\s+"), " ").trim()
        if (raw.isBlank()) return null
        val normalizedText = raw.lowercase()
        val adapter = adapters.firstOrNull { it.supports(snapshot.packageName) }
        val stage = adapter?.resolveStage(normalizedText)
            ?: fallbackStage(snapshot.category, raw)

        val category = adapter?.categoryLabel ?: snapshot.category
        val detail = when {
            snapshot.category.contains("导航") -> extractNavigationDetail(raw)
            else -> extractUsefulDetail(raw, stage)
        }
        return LiveActivityPresentation(category, stage, detail, "$category · $stage")
    }

    private fun fallbackStage(category: String, raw: String): String =
        when {
            category.contains("外卖") -> "订单更新"
            category.contains("打车") -> "行程更新"
            category.contains("导航") -> "导航更新"
            else -> raw.take(18)
        }

    private fun extractNavigationDetail(raw: String): String {
        val distance = Regex("(?i)\\d+(?:\\.\\d+)?\\s*(?:公里|千米|km|米|m)")
            .find(raw)?.value
        val eta = Regex("(?:预计|约)?\\s*\\d{1,3}\\s*分钟").find(raw)?.value
        return listOfNotNull(distance, eta).joinToString(" · ").ifBlank { raw.take(36) }
    }

    private fun extractUsefulDetail(raw: String, stage: String): String {
        val cleaned = raw.replace(stage, "")
            .replace(Regex("\\s*[·|｜]\\s*"), " · ")
            .trim(' ', '·', '|', '｜', ':', '：')
        return cleaned.takeIf { it.isNotBlank() }?.take(48) ?: raw.take(48)
    }
}
