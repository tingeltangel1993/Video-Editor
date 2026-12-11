package com.tingeltangel.videoeditor.feature.editor.timeline

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath

/**
 * Symbole der Zoom-Schaltfläche.
 *
 * - [Fit]: das bisherige Symbol (vier Pfeile nach außen, Material „Zoom Out Map“), unverändert.
 * - [Max]: das Gegenstück mit vier Pfeilen nach innen. Es entsteht aus genau demselben Pfad: jeder
 *   der vier Pfeile wird in seinem Viertel um 180° gedreht (Punktspiegelung um die Viertelmitte).
 *   Spitze und Schaft tauschen damit die Lage – die Pfeile zeigen von den Ecken auf die Mitte –,
 *   Strichstärke, Rundungen und Größe bleiben identisch.
 */
object ZoomIcons {
    val Fit: ImageVector get() = Icons.Rounded.ZoomOutMap

    val Max: ImageVector by lazy { pointInward(Icons.Rounded.ZoomOutMap, "ZoomToMax") }

    private fun pointInward(source: ImageVector, name: String): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = source.defaultWidth,
            defaultHeight = source.defaultHeight,
            viewportWidth = source.viewportWidth,
            viewportHeight = source.viewportHeight,
            tintColor = source.tintColor,
            tintBlendMode = source.tintBlendMode,
            autoMirror = source.autoMirror,
        )
        fun addAll(group: VectorGroup) {
            for (node in group) {
                when (node) {
                    is VectorPath -> builder.addPath(
                        pathData = mirrorQuadrants(node.pathData, source.viewportWidth, source.viewportHeight),
                        pathFillType = node.pathFillType,
                        name = node.name,
                        fill = node.fill,
                        fillAlpha = node.fillAlpha,
                        stroke = node.stroke,
                        strokeAlpha = node.strokeAlpha,
                        strokeLineWidth = node.strokeLineWidth,
                        strokeLineCap = node.strokeLineCap,
                        strokeLineJoin = node.strokeLineJoin,
                        strokeLineMiter = node.strokeLineMiter,
                        trimPathStart = node.trimPathStart,
                        trimPathEnd = node.trimPathEnd,
                        trimPathOffset = node.trimPathOffset,
                    )
                    is VectorGroup -> addAll(node)
                }
            }
        }
        addAll(source.root)
        return builder.build()
    }

    /**
     * Dreht jeden Teilpfad um 180° um die Mitte seines Viertels (bestimmt am Startpunkt des
     * Teilpfads). Absolute Punkte: p' = 2·m − p; relative Schritte: d' = −d. Eine Drehung um 180°
     * erhält den Umlaufsinn, Bögen behalten ihre Flags.
     */
    internal fun mirrorQuadrants(nodes: List<PathNode>, width: Float, height: Float): List<PathNode> {
        var curX = 0f
        var curY = 0f
        var startX = 0f
        var startY = 0f
        var mx = width / 4f
        var my = height / 4f
        fun quadrant(x: Float, y: Float) {
            mx = if (x < width / 2f) width / 4f else width * 3f / 4f
            my = if (y < height / 2f) height / 4f else height * 3f / 4f
        }
        fun ax(x: Float) = 2 * mx - x
        fun ay(y: Float) = 2 * my - y
        val out = ArrayList<PathNode>(nodes.size)
        for (node in nodes) {
            when (node) {
                is PathNode.MoveTo -> {
                    quadrant(node.x, node.y)
                    out += PathNode.MoveTo(ax(node.x), ay(node.y))
                    curX = node.x; curY = node.y; startX = curX; startY = curY
                }
                is PathNode.RelativeMoveTo -> {
                    curX += node.dx; curY += node.dy; startX = curX; startY = curY
                    quadrant(curX, curY)
                    // Neuer Teilpfad: absolut setzen, da sich das Viertel ändern kann
                    out += PathNode.MoveTo(ax(curX), ay(curY))
                }
                is PathNode.LineTo -> { out += PathNode.LineTo(ax(node.x), ay(node.y)); curX = node.x; curY = node.y }
                is PathNode.RelativeLineTo -> { out += PathNode.RelativeLineTo(-node.dx, -node.dy); curX += node.dx; curY += node.dy }
                is PathNode.HorizontalTo -> { out += PathNode.HorizontalTo(ax(node.x)); curX = node.x }
                is PathNode.RelativeHorizontalTo -> { out += PathNode.RelativeHorizontalTo(-node.dx); curX += node.dx }
                is PathNode.VerticalTo -> { out += PathNode.VerticalTo(ay(node.y)); curY = node.y }
                is PathNode.RelativeVerticalTo -> { out += PathNode.RelativeVerticalTo(-node.dy); curY += node.dy }
                is PathNode.CurveTo -> {
                    out += PathNode.CurveTo(ax(node.x1), ay(node.y1), ax(node.x2), ay(node.y2), ax(node.x3), ay(node.y3))
                    curX = node.x3; curY = node.y3
                }
                is PathNode.RelativeCurveTo -> {
                    out += PathNode.RelativeCurveTo(-node.dx1, -node.dy1, -node.dx2, -node.dy2, -node.dx3, -node.dy3)
                    curX += node.dx3; curY += node.dy3
                }
                is PathNode.ReflectiveCurveTo -> {
                    out += PathNode.ReflectiveCurveTo(ax(node.x1), ay(node.y1), ax(node.x2), ay(node.y2))
                    curX = node.x2; curY = node.y2
                }
                is PathNode.RelativeReflectiveCurveTo -> {
                    out += PathNode.RelativeReflectiveCurveTo(-node.dx1, -node.dy1, -node.dx2, -node.dy2)
                    curX += node.dx2; curY += node.dy2
                }
                is PathNode.QuadTo -> {
                    out += PathNode.QuadTo(ax(node.x1), ay(node.y1), ax(node.x2), ay(node.y2))
                    curX = node.x2; curY = node.y2
                }
                is PathNode.RelativeQuadTo -> {
                    out += PathNode.RelativeQuadTo(-node.dx1, -node.dy1, -node.dx2, -node.dy2)
                    curX += node.dx2; curY += node.dy2
                }
                is PathNode.ReflectiveQuadTo -> { out += PathNode.ReflectiveQuadTo(ax(node.x), ay(node.y)); curX = node.x; curY = node.y }
                is PathNode.RelativeReflectiveQuadTo -> {
                    out += PathNode.RelativeReflectiveQuadTo(-node.dx, -node.dy)
                    curX += node.dx; curY += node.dy
                }
                is PathNode.ArcTo -> {
                    out += PathNode.ArcTo(
                        node.horizontalEllipseRadius, node.verticalEllipseRadius, node.theta,
                        node.isMoreThanHalf, node.isPositiveArc, ax(node.arcStartX), ay(node.arcStartY),
                    )
                    curX = node.arcStartX; curY = node.arcStartY
                }
                is PathNode.RelativeArcTo -> {
                    out += PathNode.RelativeArcTo(
                        node.horizontalEllipseRadius, node.verticalEllipseRadius, node.theta,
                        node.isMoreThanHalf, node.isPositiveArc, -node.arcStartDx, -node.arcStartDy,
                    )
                    curX += node.arcStartDx; curY += node.arcStartDy
                }
                PathNode.Close -> { out += PathNode.Close; curX = startX; curY = startY }
            }
        }
        return out
    }
}
