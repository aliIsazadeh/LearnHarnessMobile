package com.esum.learnfarmore.ui.graph

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.StepStatus
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GraphUiLogicTest {

    @Test
    fun testPremiseRelationLabel() {
        assertEquals("Foundation", premiseRelationLabel(0))
        assertEquals("Follows from 1 idea", premiseRelationLabel(1))
        assertEquals("Follows from 2 ideas", premiseRelationLabel(2))
        assertEquals("Follows from 5 ideas", premiseRelationLabel(5))
    }

    @Test
    fun testPropositionLinks() {
        var graph = KnowledgeGraph()
        val pair1 = graph.add("Premise", emptyList(), "s1", 1L)
        val graph1 = pair1.first
        val p1 = pair1.second
        val pair2 = graph1.add("Conclusion", listOf(p1.id), "s1", 2L)
        val graph2 = pair2.first
        val p2Id = pair2.second.id

        val (premises, conclusions) = propositionLinks(graph2, p2Id)
        assertEquals(1, premises.size)
        assertEquals("Premise", premises[0].statement)
        assertEquals(0, conclusions.size)

        val (premises1, conclusions1) = propositionLinks(graph2, p1.id)
        assertEquals(0, premises1.size)
        assertEquals(1, conclusions1.size)
        assertEquals("Conclusion", conclusions1[0].statement)
    }

    @Test
    fun testPlanNodesOfSessions() {
        val session1 = newSession("s1", "Goal 1", 0L).copy(
            plan = listOf(
                PlanStep("step1", "Active Step", emptyList(), StepStatus.ACTIVE),
                PlanStep("step2", "Pending Step", emptyList(), StepStatus.PENDING)
            )
        )
        val session2 = newSession("s2", "Goal 2", 0L).copy(
            plan = emptyList()
        )

        val nodes = planNodesOf(listOf(session1, session2))
        assertEquals(2, nodes.size)
        assertEquals("plan:s1:step1", nodes[0].id)
        assertEquals(StepStatus.ACTIVE, nodes[0].status)
    }

    @Test
    fun testLayoutGraphCoordinatesAndBounds() {
        var graph = KnowledgeGraph()
        val pair1 = graph.add("Idea 1", emptyList(), "s1", 1L)
        val graph1 = pair1.first
        val p1 = pair1.second
        val pair2 = graph1.add("Idea 2", listOf(p1.id), "s1", 2L)
        val graph2 = pair2.first

        val planNodes = listOf(
            PlanNode("plan:s1:step1", "Step 1", StepStatus.ACTIVE, emptyList())
        )

        val positions = layoutGraph(graph2, planNodes)
        assertEquals(3, positions.size)
        assertTrue(positions.values.all { abs(it.x) <= 1.0001f && abs(it.y) <= 1.0001f })

        val points = positions.values.toList()
        val dist1 = (points[0] - points[1]).getDistance()
        val dist2 = (points[1] - points[2]).getDistance()
        assertTrue(dist1 > 0f)
        assertTrue(dist2 > 0f)
    }

    @Test
    fun testApplyGraphTransformZoomRangeAndCentroid() {
        val canvasSize = Size(400f, 600f)
        val minResult = applyGraphTransform(
            currentZoom = 1f,
            currentPan = Offset.Zero,
            centroid = Offset(200f, 300f),
            canvasSize = canvasSize,
            panChange = Offset.Zero,
            zoomChange = 0.05f,
        )
        assertEquals(GRAPH_MIN_ZOOM, minResult.zoom, 1e-5f)

        val maxResult = applyGraphTransform(
            currentZoom = 2f,
            currentPan = Offset.Zero,
            centroid = Offset(200f, 300f),
            canvasSize = canvasSize,
            panChange = Offset.Zero,
            zoomChange = 10f,
        )
        assertEquals(GRAPH_MAX_ZOOM, maxResult.zoom, 1e-5f)

        // Verify off-center pinch keeps world point under centroid stationary on screen
        val initialZoom = 1.2f
        val initialPan = Offset(24f, -18f)
        val centroid = Offset(90f, 150f)
        val baseScale = min(canvasSize.width, canvasSize.height) / 2f * GRAPH_FIT_SCALE
        val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
        val worldAtCentroid = (centroid - (center + initialPan)) / (baseScale * initialZoom)

        val zoomed = applyGraphTransform(
            currentZoom = initialZoom,
            currentPan = initialPan,
            centroid = centroid,
            canvasSize = canvasSize,
            panChange = Offset.Zero,
            zoomChange = 1.8f,
        )
        val screenAfter = center + zoomed.pan + worldAtCentroid * (baseScale * zoomed.zoom)
        assertEquals(centroid.x, screenAfter.x, 1e-3f)
        assertEquals(centroid.y, screenAfter.y, 1e-3f)
    }

    @Test
    fun testPlaceNonOverlappingLabelsAdjacentDenseAndSpread() {
        val labelPadding = 4f
        val labelGap = 5f

        // 1. Two adjacent nodes with wide labels should BOTH be placed without intersecting
        val adjacentCandidates = listOf(
            LabelCandidate("n1", anchorX = 200f, anchorY = 200f, nodeRadius = 9f, width = 120f, height = 20f, priority = 20),
            LabelCandidate("n2", anchorX = 240f, anchorY = 200f, nodeRadius = 9f, width = 120f, height = 20f, priority = 20),
        )
        val adjacentObstacles = adjacentCandidates.map {
            NodeObstacle(it.id, LabelRect(it.anchorX - 11f, it.anchorY - 11f, it.anchorX + 11f, it.anchorY + 11f))
        }
        val placedAdjacent = placeNonOverlappingLabels(adjacentCandidates, adjacentObstacles, labelGap, labelPadding)
        assertEquals(2, placedAdjacent.size)
        assertFalse(placedAdjacent[0].rect.intersects(placedAdjacent[1].rect, padding = labelPadding))

        // 2. Dense cluster of 10 closely packed nodes: zero pairwise intersection and selected label kept
        val denseCandidates = (0 until 10).map { i ->
            val selected = i == 7
            LabelCandidate(
                id = "d$i",
                anchorX = 200f + (i % 3) * 18f,
                anchorY = 200f + (i / 3) * 18f,
                nodeRadius = if (selected) 13f else 9f,
                width = 110f,
                height = 18f,
                priority = if (selected) 100 else 20,
                forceVisible = selected,
            )
        }
        val denseObstacles = denseCandidates.map {
            NodeObstacle(it.id, LabelRect(it.anchorX - 12f, it.anchorY - 12f, it.anchorX + 12f, it.anchorY + 12f))
        }
        val placedDense = placeNonOverlappingLabels(denseCandidates, denseObstacles, labelGap, labelPadding)
        assertTrue(placedDense.any { it.id == "d7" }, "Selected node label must stay visible")
        for (i in placedDense.indices) {
            for (j in i + 1 until placedDense.size) {
                assertFalse(
                    placedDense[i].rect.intersects(placedDense[j].rect, padding = labelPadding),
                    "Labels ${placedDense[i].id} and ${placedDense[j].id} overlapped",
                )
            }
        }

        // 3. Spread-apart nodes (zoomed in): all labels are placed with zero overlap
        val spreadCandidates = (0 until 6).map { i ->
            LabelCandidate(
                id = "s$i",
                anchorX = 100f + i * 200f,
                anchorY = 300f,
                nodeRadius = 9f,
                width = 120f,
                height = 20f,
                priority = 20,
            )
        }
        val spreadObstacles = spreadCandidates.map {
            NodeObstacle(it.id, LabelRect(it.anchorX - 11f, it.anchorY - 11f, it.anchorX + 11f, it.anchorY + 11f))
        }
        val placedSpread = placeNonOverlappingLabels(spreadCandidates, spreadObstacles, labelGap, labelPadding)
        assertEquals(6, placedSpread.size)
        for (i in placedSpread.indices) {
            for (j in i + 1 until placedSpread.size) {
                assertFalse(placedSpread[i].rect.intersects(placedSpread[j].rect, padding = labelPadding))
            }
        }
    }
}
