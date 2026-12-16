package com.pettagam.app.ai

import org.json.JSONArray
import org.json.JSONObject

/** unit: "money" | "count" | "percent". `estimate`: worked out by the AI, not read from the app's data. */
data class Figure(val label: String, val value: Double, val unit: String = "money", val estimate: Boolean = false)

/** `value2`: money in, for "flow" charts (value is money out). color: "#hex"; icon: "ms:…" or a line icon. */
data class ReportPoint(val label: String, val value: Double, val value2: Double? = null, val color: String? = null, val icon: String? = null)

/** type: "shares" (ranked parts of a whole) | "bars" (per month or item) | "flow" (in / out per month). Rupees. */
data class ReportChart(val title: String, val type: String, val points: List<ReportPoint>)

/** A report the AI composed; its figures and chart points were filled in by the app (ai/Tools.kt). */
data class Report(
  val id: String,
  val title: String,
  val period: String,
  val createdAt: Long,
  val figures: List<Figure> = emptyList(),
  val charts: List<ReportChart> = emptyList(),
  val findings: List<String> = emptyList(),
  val suggestions: List<String> = emptyList(),
)

internal fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }.map(f)
internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }
internal fun JSONObject.text(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }

fun Report.toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("period", period).put("createdAt", createdAt)
  .put("figures", JSONArray(figures.map { JSONObject().put("label", it.label).put("value", it.value).put("unit", it.unit).put("estimate", it.estimate) }))
  .put(
    "charts",
    JSONArray(
      charts.map { c ->
        JSONObject().put("title", c.title).put("type", c.type).put(
          "points", JSONArray(c.points.map { JSONObject().put("label", it.label).put("value", it.value).putOpt("value2", it.value2).putOpt("color", it.color).putOpt("icon", it.icon) }),
        )
      },
    ),
  )
  .put("findings", JSONArray(findings)).put("suggestions", JSONArray(suggestions))

fun reportOf(j: JSONObject) = Report(
  j.optString("id"), j.optString("title"), j.optString("period"), j.optLong("createdAt"),
  j.optJSONArray("figures").mapObjects { Figure(it.optString("label"), it.optDouble("value", 0.0), it.optString("unit", "money"), it.optBoolean("estimate")) },
  j.optJSONArray("charts").mapObjects { c ->
    ReportChart(
      c.optString("title"), c.optString("type"),
      c.optJSONArray("points").mapObjects { ReportPoint(it.optString("label"), it.optDouble("value", 0.0), if (it.has("value2")) it.optDouble("value2") else null, it.text("color"), it.text("icon")) },
    )
  },
  j.optJSONArray("findings").strings(), j.optJSONArray("suggestions").strings(),
)
