package com.esum.learnfarmore.ui.roadmap

import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import com.esum.learnfarmore.domain.PlanStep
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoadmapLayoutTest {

    @Test
    fun dagLevelsFollowDeepestPrerequisiteAndKeepEveryEdge() {
        val steps = listOf(
            PlanStep("a", "A"),
            PlanStep("b", "B"),
            PlanStep("c", "C", dependsOn = listOf("a", "b")),
            PlanStep("d", "D", dependsOn = listOf("c")),
            PlanStep("e", "E", dependsOn = listOf("a")),
        )
        val dag = roadmapDagLayout(steps)
        assertEquals(1, dag.placements.getValue("a").level)
        assertEquals(1, dag.placements.getValue("b").level)
        assertEquals(2, dag.placements.getValue("c").level)
        assertEquals(3, dag.placements.getValue("d").level)
        assertEquals(2, dag.placements.getValue("e").level)
        assertEquals(4, dag.placements.getValue("goal").level)
        assertEquals(5, dag.levels)
        assertEquals(
            listOf("probe" to "a", "probe" to "b", "a" to "c", "b" to "c", "c" to "d", "a" to "e", "d" to "goal", "e" to "goal"),
            dag.edges,
        )
    }

    @Test
    fun dagSurvivesCyclesUnknownIdsAndEmptyPlans() {
        val cyclic = roadmapDagLayout(
            listOf(PlanStep("x", "X", dependsOn = listOf("y", "ghost")), PlanStep("y", "Y", dependsOn = listOf("x"))),
        )
        assertEquals(setOf("probe", "x", "y", "goal"), cyclic.placements.keys)

        val empty = roadmapDagLayout(emptyList())
        assertEquals(listOf("probe" to "goal"), empty.edges)
        assertEquals(2, empty.levels)
    }

    @Test
    fun scrollTargetPrefersCurrentThenOpenThenDone() {
        val withCurrent = listOf(
            RoadmapNode("probe", "Start", RoadmapNodeState.DONE, isProbe = true),
            RoadmapNode("s1", "One", RoadmapNodeState.DONE),
            RoadmapNode("s2", "Two", RoadmapNodeState.CURRENT),
            RoadmapNode("s3", "Three", RoadmapNodeState.LOCKED),
        )
        assertEquals(2, roadmapScrollTargetIndex(withCurrent))

        val allDone = withCurrent.map { it.copy(state = RoadmapNodeState.DONE) }
        assertEquals(3, roadmapScrollTargetIndex(allDone))
    }

    @Test
    fun fitAndMinZoomScaleDownLargeDag() {
        val viewportW = 360f
        val viewportH = 600f
        val contentW = 6f * ROADMAP_CELL_WIDTH_DP + ROADMAP_PAD_X_DP * 2f
        val contentH = 10f * ROADMAP_CELL_HEIGHT_DP + ROADMAP_PAD_TOP_DP + ROADMAP_PAD_BOTTOM_DP

        val fitZoom = roadmapFitZoom(viewportW, viewportH, contentW, contentH)
        val minZoom = roadmapMinZoom(viewportW, viewportH, contentW, contentH)

        assertTrue(fitZoom < 0.5f, "Expected fitZoom < 0.5f for large DAG, got $fitZoom")
        assertTrue(minZoom < fitZoom, "Expected minZoom ($minZoom) < fitZoom ($fitZoom)")
        assertTrue(contentW * fitZoom <= viewportW + 0.01f)
        assertTrue(contentH * fitZoom <= viewportH + 0.01f)

        val fitted = roadmapFitTransform(viewportW, viewportH, contentW, contentH)
        assertEquals(fitZoom, fitted.zoom, 1e-5f)
        assertEquals((viewportW - contentW * fitZoom) / 2f, fitted.panX, 1e-3f)
        assertEquals((viewportH - contentH * fitZoom) / 2f, fitted.panY, 1e-3f)
    }

    @Test
    fun applyRoadmapTransformAllowsMinZoomPreservesFocalPointAndCentersWhenSmall() {
        val viewportW = 400f
        val viewportH = 700f
        val contentW = 1200f
        val contentH = 1800f
        val minZoom = roadmapMinZoom(viewportW, viewportH, contentW, contentH)

        // Zoom in/out around an off-center centroid when content stays larger than viewport
        val start = ViewportTransform(zoom = 1f, panX = -300f, panY = -400f)
        val centroidX = 120f
        val centroidY = 210f
        val zoomedIn = applyRoadmapTransform(
            current = start,
            centroidX = centroidX,
            centroidY = centroidY,
            panDeltaX = 0f,
            panDeltaY = 0f,
            zoomChange = 1.5f,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            contentWidth = contentW,
            contentHeight = contentH,
        )
        val worldBeforeX = (centroidX - start.panX) / start.zoom
        val worldBeforeY = (centroidY - start.panY) / start.zoom
        val worldAfterX = (centroidX - zoomedIn.panX) / zoomedIn.zoom
        val worldAfterY = (centroidY - zoomedIn.panY) / zoomedIn.zoom
        assertEquals(worldBeforeX, worldAfterX, 1e-3f)
        assertEquals(worldBeforeY, worldAfterY, 1e-3f)

        // Zooming way out reaches minZoom and centers content when smaller than viewport
        val zoomedOut = applyRoadmapTransform(
            current = start,
            centroidX = 200f,
            centroidY = 350f,
            panDeltaX = 0f,
            panDeltaY = 0f,
            zoomChange = 0.05f,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            contentWidth = contentW,
            contentHeight = contentH,
        )
        assertEquals(minZoom, zoomedOut.zoom, 1e-5f)
        assertEquals((viewportW - contentW * minZoom) / 2f, zoomedOut.panX, 1e-3f)
        assertEquals((viewportH - contentH * minZoom) / 2f, zoomedOut.panY, 1e-3f)
    }

    @Test
    fun edgeDetourRoutesAroundIntermediateNodes() {
        val linearWithSkip = roadmapDagLayout(
            listOf(
                PlanStep("s1", "One"),
                PlanStep("s2", "Two", dependsOn = listOf("s1")),
                PlanStep("s3", "Three", dependsOn = listOf("s1", "s2")),
            ),
        )
        assertEquals(0f, roadmapEdgeDetourColumns(linearWithSkip, "s1", "s2"))
        assertTrue(abs(roadmapEdgeDetourColumns(linearWithSkip, "s1", "s3")) > 0f)

        val unobstructedDag = DagLayout(
            placements = mapOf(
                "top" to DagPlacement(0f, 0),
                "side" to DagPlacement(1.5f, 1),
                "bottom" to DagPlacement(0f, 2),
            ),
            edges = listOf("top" to "bottom", "top" to "side", "side" to "bottom"),
            levels = 3,
            columns = 2f,
        )
        assertEquals(0f, roadmapEdgeDetourColumns(unobstructedDag, "top", "bottom"))
    }
}
