package com.esum.learnfarmore.ui.graph

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

const val GRAPH_MIN_ZOOM = 0.2f
const val GRAPH_MAX_ZOOM = 8f
const val GRAPH_FIT_SCALE = 0.76f

data class GraphViewTransform(val zoom: Float, val pan: Offset)

fun applyGraphTransform(
    currentZoom: Float,
    currentPan: Offset,
    centroid: Offset,
    canvasSize: Size,
    panChange: Offset,
    zoomChange: Float,
): GraphViewTransform {
    val newZoom = (currentZoom * zoomChange).coerceIn(GRAPH_MIN_ZOOM, GRAPH_MAX_ZOOM)
    val ratio = if (currentZoom > 0f) newZoom / currentZoom else 1f
    val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
    val delta = centroid - center
    val newPan = currentPan * ratio + delta * (1f - ratio) + panChange
    return GraphViewTransform(newZoom, newPan)
}

data class LabelRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun intersects(other: LabelRect, padding: Float = 0f): Boolean =
        left - padding < other.right &&
            right + padding > other.left &&
            top - padding < other.bottom &&
            bottom + padding > other.top
}

data class NodeObstacle(val id: String, val rect: LabelRect)

data class LabelCandidate(
    val id: String,
    val anchorX: Float,
    val anchorY: Float,
    val nodeRadius: Float,
    val width: Float,
    val height: Float,
    val priority: Int,
    val forceVisible: Boolean = false,
)

data class PlacedLabel(val id: String, val rect: LabelRect)

fun placeNonOverlappingLabels(
    candidates: List<LabelCandidate>,
    obstacles: List<NodeObstacle>,
    labelGap: Float,
    labelPadding: Float,
): List<PlacedLabel> {
    val sorted = candidates.sortedWith(compareByDescending<LabelCandidate> { it.priority }.thenBy { it.id })
    val placed = ArrayList<PlacedLabel>(sorted.size)
    sorted.forEach { candidate ->
        val below = LabelRect(
            left = candidate.anchorX - candidate.width / 2f,
            top = candidate.anchorY + candidate.nodeRadius + labelGap,
            right = candidate.anchorX + candidate.width / 2f,
            bottom = candidate.anchorY + candidate.nodeRadius + labelGap + candidate.height,
        )
        val above = LabelRect(
            left = candidate.anchorX - candidate.width / 2f,
            top = candidate.anchorY - candidate.nodeRadius - labelGap - candidate.height,
            right = candidate.anchorX + candidate.width / 2f,
            bottom = candidate.anchorY - candidate.nodeRadius - labelGap,
        )
        val right = LabelRect(
            left = candidate.anchorX + candidate.nodeRadius + labelGap,
            top = candidate.anchorY - candidate.height / 2f,
            right = candidate.anchorX + candidate.nodeRadius + labelGap + candidate.width,
            bottom = candidate.anchorY + candidate.height / 2f,
        )
        val left = LabelRect(
            left = candidate.anchorX - candidate.nodeRadius - labelGap - candidate.width,
            top = candidate.anchorY - candidate.height / 2f,
            right = candidate.anchorX - candidate.nodeRadius - labelGap,
            bottom = candidate.anchorY + candidate.height / 2f,
        )
        val options = listOf(below, above, right, left)
        val chosen = options.firstOrNull { rect ->
            placed.none { it.rect.intersects(rect, padding = labelPadding) } &&
                obstacles.none { it.id != candidate.id && it.rect.intersects(rect, padding = 0f) }
        } ?: options.firstOrNull { rect ->
            placed.none { it.rect.intersects(rect, padding = labelPadding) }
        }
        if (chosen != null) {
            placed += PlacedLabel(candidate.id, chosen)
        } else if (candidate.forceVisible) {
            placed += PlacedLabel(candidate.id, below)
        }
    }
    return placed
}
