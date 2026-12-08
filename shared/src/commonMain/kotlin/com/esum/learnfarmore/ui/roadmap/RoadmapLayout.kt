package com.esum.learnfarmore.ui.roadmap

import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import com.esum.learnfarmore.domain.PlanStep
import kotlin.math.abs
import kotlin.math.min

/** Size of one roadmap cell (node bubble plus its label). */
const val ROADMAP_CELL_WIDTH_DP = 156f
const val ROADMAP_CELL_HEIGHT_DP = 160f
const val ROADMAP_PAD_X_DP = 48f
const val ROADMAP_PAD_TOP_DP = 28f
const val ROADMAP_PAD_BOTTOM_DP = 40f
const val ROADMAP_MAX_ZOOM = 2.5f

data class ViewportTransform(val zoom: Float, val panX: Float, val panY: Float)

/** [column] is in cell units and may be fractional so narrow levels stay centered. [level] counts from the top. */
data class DagPlacement(val column: Float, val level: Int)

data class DagLayout(
    val placements: Map<String, DagPlacement>,
    /** (prerequisite id, dependent id). Every depends_on entry is its own edge. */
    val edges: List<Pair<String, String>>,
    val levels: Int,
    val columns: Float,
)

/**
 * Layers the plan top to bottom: probe on level 0, each step one level below its deepest prerequisite,
 * goal on the last level. Steps that share a level sit side by side.
 */
fun roadmapDagLayout(steps: List<PlanStep>): DagLayout {
    val byId = steps.associateBy { it.id }
    val memo = HashMap<String, Int>()
    val visiting = HashSet<String>()
    val stepLevels = steps.associate { it.id to stepLevel(it.id, byId, memo, visiting) }
    val goalLevel = (stepLevels.values.maxOrNull() ?: 0) + 1

    val edges = mutableListOf<Pair<String, String>>()
    val dependedOn = HashSet<String>()
    steps.forEach { step ->
        val prerequisites = step.dependsOn.filter { it != step.id && it in byId }.distinct()
        dependedOn += prerequisites
        if (prerequisites.isEmpty()) edges += "probe" to step.id
        prerequisites.forEach { edges += it to step.id }
    }
    if (steps.isEmpty()) {
        edges += "probe" to "goal"
    } else {
        steps.filter { it.id !in dependedOn }.forEach { edges += it.id to "goal" }
    }

    val levelIds = LinkedHashMap<Int, MutableList<String>>()
    fun place(level: Int, id: String) {
        levelIds.getOrPut(level) { mutableListOf() }.add(id)
    }
    place(0, "probe")
    steps.forEach { place(stepLevels.getValue(it.id), it.id) }
    place(goalLevel, "goal")

    val columns = levelIds.values.maxOf { it.size }.toFloat()
    val placements = HashMap<String, DagPlacement>()
    levelIds.forEach { (level, ids) ->
        val offset = (columns - ids.size) / 2f
        ids.forEachIndexed { i, id -> placements[id] = DagPlacement(offset + i, level) }
    }
    return DagLayout(placements, edges, levels = goalLevel + 1, columns = columns)
}

/** Level of [id]: 1 for a step with no prerequisites, otherwise one below its deepest prerequisite. Cycles are cut. */
private fun stepLevel(
    id: String,
    byId: Map<String, PlanStep>,
    memo: MutableMap<String, Int>,
    visiting: MutableSet<String>,
): Int {
    memo[id]?.let { return it }
    if (!visiting.add(id)) return 0
    val deepest = byId.getValue(id).dependsOn
        .filter { it != id && it in byId }
        .maxOfOrNull { stepLevel(it, byId, memo, visiting) } ?: 0
    visiting.remove(id)
    return (deepest + 1).also { memo[id] = it }
}

fun roadmapScrollTargetIndex(nodes: List<RoadmapNode>): Int {
    val current = nodes.indexOfFirst { it.state == RoadmapNodeState.CURRENT }
    if (current >= 0) return current
    val open = nodes.indexOfFirst { it.state == RoadmapNodeState.OPEN }
    if (open >= 0) return open
    return nodes.indexOfLast { it.state == RoadmapNodeState.DONE }.coerceAtLeast(0)
}

fun roadmapFitZoom(
    viewportWidth: Float,
    viewportHeight: Float,
    contentWidth: Float,
    contentHeight: Float,
    marginFraction: Float = 0.94f,
): Float {
    if (viewportWidth <= 0f || viewportHeight <= 0f || contentWidth <= 0f || contentHeight <= 0f) return 1f
    return min(
        (viewportWidth * marginFraction) / contentWidth,
        (viewportHeight * marginFraction) / contentHeight,
    ).coerceAtMost(1f)
}

fun roadmapMinZoom(
    viewportWidth: Float,
    viewportHeight: Float,
    contentWidth: Float,
    contentHeight: Float,
): Float = min(
    roadmapFitZoom(viewportWidth, viewportHeight, contentWidth, contentHeight) * 0.85f,
    0.5f,
).coerceAtLeast(0.12f)

fun clampRoadmapPan(
    transform: ViewportTransform,
    viewportWidth: Float,
    viewportHeight: Float,
    contentWidth: Float,
    contentHeight: Float,
): ViewportTransform {
    if (viewportWidth <= 0f || viewportHeight <= 0f || contentWidth <= 0f || contentHeight <= 0f) return transform
    val scaledW = contentWidth * transform.zoom
    val scaledH = contentHeight * transform.zoom
    val panX = if (scaledW <= viewportWidth) {
        (viewportWidth - scaledW) / 2f
    } else {
        transform.panX.coerceIn(viewportWidth - scaledW - viewportWidth * 0.15f, viewportWidth * 0.15f)
    }
    val panY = if (scaledH <= viewportHeight) {
        (viewportHeight - scaledH) / 2f
    } else {
        transform.panY.coerceIn(viewportHeight - scaledH - viewportHeight * 0.15f, viewportHeight * 0.15f)
    }
    return transform.copy(panX = panX, panY = panY)
}

fun roadmapFitTransform(
    viewportWidth: Float,
    viewportHeight: Float,
    contentWidth: Float,
    contentHeight: Float,
): ViewportTransform {
    val fit = roadmapFitZoom(viewportWidth, viewportHeight, contentWidth, contentHeight)
    return clampRoadmapPan(ViewportTransform(fit, 0f, 0f), viewportWidth, viewportHeight, contentWidth, contentHeight)
}

fun roadmapFocusTransform(
    zoom: Float,
    focusX: Float,
    focusY: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    contentWidth: Float,
    contentHeight: Float,
): ViewportTransform {
    val panX = viewportWidth / 2f - focusX * zoom
    val panY = viewportHeight * 0.35f - focusY * zoom
    return clampRoadmapPan(ViewportTransform(zoom, panX, panY), viewportWidth, viewportHeight, contentWidth, contentHeight)
}

fun applyRoadmapTransform(
    current: ViewportTransform,
    centroidX: Float,
    centroidY: Float,
    panDeltaX: Float,
    panDeltaY: Float,
    zoomChange: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    contentWidth: Float,
    contentHeight: Float,
): ViewportTransform {
    val minZoom = roadmapMinZoom(viewportWidth, viewportHeight, contentWidth, contentHeight)
    val newZoom = (current.zoom * zoomChange).coerceIn(minZoom, ROADMAP_MAX_ZOOM)
    val ratio = if (current.zoom > 0f) newZoom / current.zoom else 1f
    val rawPanX = centroidX - (centroidX - current.panX) * ratio + panDeltaX
    val rawPanY = centroidY - (centroidY - current.panY) * ratio + panDeltaY
    return clampRoadmapPan(
        ViewportTransform(newZoom, rawPanX, rawPanY),
        viewportWidth,
        viewportHeight,
        contentWidth,
        contentHeight,
    )
}

fun roadmapEdgeDetourColumns(dag: DagLayout, fromId: String, toId: String): Float {
    val from = dag.placements[fromId] ?: return 0f
    val to = dag.placements[toId] ?: return 0f
    val levelSpan = to.level - from.level
    if (levelSpan <= 1) return 0f
    val blocked = dag.placements.any { (id, mid) ->
        if (id == fromId || id == toId || mid.level !in (from.level + 1) until to.level) return@any false
        val expectedCol = from.column + (to.column - from.column) * ((mid.level - from.level).toFloat() / levelSpan.toFloat())
        abs(mid.column - expectedCol) < 0.55f
    }
    if (!blocked) return 0f
    if (from.column == 0f && to.column == 0f) return 0.58f
    val midCol = (from.column + to.column) / 2f
    return if (midCol < (dag.columns - 1f) / 2f) -0.58f else 0.58f
}
