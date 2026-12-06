package com.esum.learnfarmore.ui.roadmap

import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import kotlin.math.sin

/**
 * Horizontal winding S-curve offset in `[-1f, 1f]` for node [index].
 * Index 0 (start/probe) and the last node stay centered when passed through [roadmapNodeXFraction].
 */
fun roadmapNodeOffsetFraction(index: Int): Float =
    sin(index * 0.9f).coerceIn(-1f, 1f)

fun roadmapNodeXFraction(index: Int, totalCount: Int): Float = when {
    index <= 0 || index >= totalCount - 1 -> 0f
    else -> roadmapNodeOffsetFraction(index)
}

fun roadmapScrollTargetIndex(nodes: List<RoadmapNode>): Int {
    val current = nodes.indexOfFirst { it.state == RoadmapNodeState.CURRENT }
    if (current >= 0) return current
    val open = nodes.indexOfFirst { it.state == RoadmapNodeState.OPEN }
    if (open >= 0) return open
    return nodes.indexOfLast { it.state == RoadmapNodeState.DONE }.coerceAtLeast(0)
}
