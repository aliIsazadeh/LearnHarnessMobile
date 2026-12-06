package com.esum.learnfarmore.ui.roadmap

import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import com.esum.learnfarmore.domain.PlanStep

/** Size of one roadmap cell (node bubble plus its label). */
const val ROADMAP_CELL_WIDTH_DP = 132f
const val ROADMAP_CELL_HEIGHT_DP = 140f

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
