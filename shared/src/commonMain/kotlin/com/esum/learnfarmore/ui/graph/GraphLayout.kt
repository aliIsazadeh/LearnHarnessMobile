package com.esum.learnfarmore.ui.graph

import androidx.compose.ui.geometry.Offset
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic force-directed (Fruchterman–Reingold) layout. Positions are normalized so the
 * graph fits in [-1, 1] on both axes with its aspect ratio preserved. O(n² · iterations).
 */
/** A plan step drawn on the map. [id] is unique across sessions; [dependsOn] holds other plan node ids. */
data class PlanNode(val id: String, val title: String, val status: StepStatus, val dependsOn: List<String>)

fun planNodeId(sessionId: String, stepId: String) = "plan:$sessionId:$stepId"

/** The session a plan node id belongs to, or null for a proposition id. */
fun planSessionId(nodeId: String): String? =
    if (nodeId.startsWith("plan:")) nodeId.removePrefix("plan:").substringBefore(':') else null

/** Plan steps of every session, including finished ones, so their done status stays visible. */
fun planNodesOf(sessions: List<Session>): List<PlanNode> = sessions
    .flatMap { session ->
        session.plan.map { step ->
            PlanNode(
                id = planNodeId(session.id, step.id),
                title = step.title,
                status = step.status,
                dependsOn = step.dependsOn.map { planNodeId(session.id, it) },
            )
        }
    }

fun layoutGraph(graph: KnowledgeGraph, plan: List<PlanNode> = emptyList(), iterations: Int = 300): Map<String, Offset> {
    val nodeIds = graph.propositions.map { it.id } + plan.map { it.id }
    val links = graph.propositions.flatMap { node -> node.premiseIds.map { it to node.id } } +
        plan.flatMap { node -> node.dependsOn.map { it to node.id } }
    return layoutNodes(nodeIds, links, iterations)
}

private fun layoutNodes(nodeIds: List<String>, links: List<Pair<String, String>>, iterations: Int): Map<String, Offset> {
    if (nodeIds.isEmpty()) return emptyMap()
    if (nodeIds.size == 1) return mapOf(nodeIds.single() to Offset.Zero)

    val n = nodeIds.size
    val index = nodeIds.withIndex().associate { (i, id) -> id to i }
    val edges = links.mapNotNull { (from, to) ->
        val a = index[from]
        val b = index[to]
        if (a != null && b != null) a to b else null
    }
    val xs = FloatArray(n) { cos(2 * PI * it / n).toFloat() }
    val ys = FloatArray(n) { sin(2 * PI * it / n).toFloat() }
    val k = 1f / sqrt(n.toFloat())
    val dx = FloatArray(n)
    val dy = FloatArray(n)

    repeat(iterations) { iteration ->
        dx.fill(0f)
        dy.fill(0f)
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val ox = xs[i] - xs[j]
                val oy = ys[i] - ys[j]
                val dist = max(sqrt(ox * ox + oy * oy), MIN_DISTANCE)
                val force = k * k / dist
                dx[i] += ox / dist * force
                dy[i] += oy / dist * force
                dx[j] -= ox / dist * force
                dy[j] -= oy / dist * force
            }
        }
        edges.forEach { (a, b) ->
            val ox = xs[a] - xs[b]
            val oy = ys[a] - ys[b]
            val dist = max(sqrt(ox * ox + oy * oy), MIN_DISTANCE)
            val force = dist * dist / k
            dx[a] -= ox / dist * force
            dy[a] -= oy / dist * force
            dx[b] += ox / dist * force
            dy[b] += oy / dist * force
        }
        val temperature = START_TEMPERATURE * (1f - iteration / iterations.toFloat()) + MIN_TEMPERATURE
        for (i in 0 until n) {
            dx[i] -= xs[i] * GRAVITY
            dy[i] -= ys[i] * GRAVITY
            val length = max(sqrt(dx[i] * dx[i] + dy[i] * dy[i]), 1e-6f)
            val step = min(length, temperature)
            xs[i] += dx[i] / length * step
            ys[i] += dy[i] / length * step
        }
    }

    val centerX = (xs.min() + xs.max()) / 2
    val centerY = (ys.min() + ys.max()) / 2
    val half = max(max(xs.max() - xs.min(), ys.max() - ys.min()) / 2, 1e-3f)
    return nodeIds.withIndex().associate { (i, id) ->
        id to Offset((xs[i] - centerX) / half, (ys[i] - centerY) / half)
    }
}

private const val MIN_DISTANCE = 0.01f
private const val START_TEMPERATURE = 0.1f
private const val MIN_TEMPERATURE = 0.001f
private const val GRAVITY = 0.05f
