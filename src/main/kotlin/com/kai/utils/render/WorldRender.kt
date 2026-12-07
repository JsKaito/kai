package com.kai.utils.render

import com.kai.Kai
import com.kai.events.render.WorldRenderEvent
import com.kai.mixin.RenderPipelinesAccessor
import com.kai.mixin.RenderTypeAccessor
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Optional
import kotlin.math.sqrt

//? if >=26.3 {
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
//?} else if >=26.2 {
/*import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.PrimitiveTopology
*///?} else {
/*import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.vertex.VertexFormat
*///?}

/**
 * Draws waypoints in the world during [WorldRenderEvent]: boxes, lines, beacon beams and text that face the camera.
 * Everything can be seen through blocks: the render types are vanilla's line and filled-box ones without the depth
 * test (like SkyHanni's), made through mixin accessors since vanilla keeps those parts private.
 * Colors are ARGB ints, like 0xFF55FF55.
 */
object WorldRender {
    private val LINES_XRAY: RenderType by lazy {
        renderType("lines_xray", RenderPipelinesAccessor.`kai$linesSnippet`(), lines = true)
    }

    private val FILLED_XRAY: RenderType by lazy {
        renderType("filled_xray", RenderPipelinesAccessor.`kai$debugFilledSnippet`(), lines = false)
    }

    private fun renderType(name: String, snippet: RenderPipeline.Snippet, lines: Boolean): RenderType {
        val builder = RenderPipeline.builder(snippet)
            .withLocation(Identifier.fromNamespaceAndPath(Kai.MOD_ID, "pipeline/$name"))
        val format = if (lines) DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH else DefaultVertexFormat.POSITION_COLOR
        //? if >=26.2 {
        builder.withVertexBinding(0, format)
            .withPrimitiveTopology(if (lines) PrimitiveTopology.LINES else PrimitiveTopology.TRIANGLE_STRIP)
        //?} else {
        /*builder.withVertexFormat(format, if (lines) VertexFormat.Mode.LINES else VertexFormat.Mode.TRIANGLE_STRIP)
        *///?}
        // No depth test: seen through blocks
        builder.withDepthStencilState(Optional.empty())
        val pipeline = builder.build()
        return RenderTypeAccessor.`kai$create`("${Kai.MOD_ID}_$name", RenderSetup.builder(pipeline).createRenderSetup())
    }

    private const val FULL_BRIGHT = 0xF000F0

    /** Runs [draw] with the pose moved so world coordinates can be used directly. */
    private inline fun WorldRenderEvent.inWorld(draw: () -> Unit) {
        poseStack.pushPose()
        poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z)
        draw()
        poseStack.popPose()
    }

    /** A see-through line from [from] to [to]. */
    fun WorldRenderEvent.line(from: Vec3, to: Vec3, color: Int, width: Float = 2f) = lines(listOf(from to to), color, width)

    fun WorldRenderEvent.lines(segments: List<Pair<Vec3, Vec3>>, color: Int, width: Float = 2f) {
        if (segments.isEmpty()) return
        inWorld {
            collector.submitCustomGeometry(poseStack, LINES_XRAY) { pose, buffer ->
                for ((from, to) in segments) {
                    val normal = to.subtract(from).normalize()
                    buffer.lineVertex(pose, from, normal, color, width)
                    buffer.lineVertex(pose, to, normal, color, width)
                }
            }
        }
    }

    private fun VertexConsumer.lineVertex(pose: PoseStack.Pose, point: Vec3, normal: Vec3, color: Int, width: Float) {
        addVertex(pose, point.x.toFloat(), point.y.toFloat(), point.z.toFloat())
            .setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, color ushr 24)
            .setNormal(pose, normal.x.toFloat(), normal.y.toFloat(), normal.z.toFloat())
            .setLineWidth(width)
    }

    /** A see-through line from the middle of the screen (just in front of the camera) to [to]. */
    fun WorldRenderEvent.lineFromCrosshair(to: Vec3, color: Int, width: Float = 2f) {
        // The look of the player's view, so the line starts exactly at the crosshair
        val view = Minecraft.getInstance().cameraEntity?.getViewVector(partialTicks)
        val look = view?.let { org.joml.Vector3f(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) }
            ?: org.joml.Vector3f(0f, 0f, -1f).rotate(cameraRotation)
        val start = cameraPos.add(look.x * 2.0, look.y * 2.0, look.z * 2.0)
        line(start, to, color, width)
    }

    /** A see-through filled box. */
    fun WorldRenderEvent.filledBox(box: AABB, color: Int) {
        val r = (color shr 16 and 0xFF) / 255f
        val g = (color shr 8 and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val a = (color ushr 24) / 255f
        inWorld {
            collector.submitCustomGeometry(poseStack, FILLED_XRAY) { pose, buffer ->
                chainedBox(pose, buffer, box, r, g, b, a)
            }
        }
    }

    /** The 12 edges of [box] as see-through lines. */
    fun WorldRenderEvent.boxOutline(box: AABB, color: Int, width: Float = 2f) {
        val c = listOf(
            Vec3(box.minX, box.minY, box.minZ), Vec3(box.maxX, box.minY, box.minZ),
            Vec3(box.maxX, box.minY, box.maxZ), Vec3(box.minX, box.minY, box.maxZ),
            Vec3(box.minX, box.maxY, box.minZ), Vec3(box.maxX, box.maxY, box.minZ),
            Vec3(box.maxX, box.maxY, box.maxZ), Vec3(box.minX, box.maxY, box.maxZ),
        )
        val edges = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4, 0 to 4, 1 to 5, 2 to 6, 3 to 7)
        lines(edges.map { (i, j) -> c[i] to c[j] }, color, width)
    }

    /**
     * Text over [location] that faces the camera and is seen through blocks. It keeps a readable size at any
     * distance: far away it is drawn closer to the camera, in the same direction (like SkyHanni's dynamic text).
     * [line] moves it down by whole lines, for a second line under the first.
     */
    fun WorldRenderEvent.text(location: Vec3, text: Component, scale: Double = 1.0, line: Int = 0) {
        val toText = location.subtract(cameraPos)
        val distance = toText.length().coerceAtLeast(5.0)
        val renderDistance = distance.coerceAtMost(50.0)
        val renderPos = cameraPos.add(toText.scale(renderDistance / distance))
        val size = (renderDistance / 12 * scale * 0.05).toFloat()
        val font = Minecraft.getInstance().font

        poseStack.pushPose()
        poseStack.translate(renderPos.x - cameraPos.x, renderPos.y - cameraPos.y, renderPos.z - cameraPos.z)
        poseStack.last().pose().rotate(cameraRotation)
        poseStack.scale(size, -size, size)
        collector.submitText(
            poseStack, -font.width(text) / 2f, line * 10f, text.visualOrderText, true,
            Font.DisplayMode.SEE_THROUGH, FULL_BRIGHT, -1, 0, 0,
        )
        poseStack.popPose()
    }

    fun distance(a: Vec3, b: Vec3): Double = sqrt(a.distanceToSqr(b))

    /** A filled box as one triangle strip, with repeated vertices between faces (like vanilla's debug boxes). */
    private fun chainedBox(pose: PoseStack.Pose, buffer: VertexConsumer, box: AABB, r: Float, g: Float, b: Float, a: Float) {
        val x0 = box.minX.toFloat()
        val y0 = box.minY.toFloat()
        val z0 = box.minZ.toFloat()
        val x1 = box.maxX.toFloat()
        val y1 = box.maxY.toFloat()
        val z1 = box.maxZ.toFloat()
        fun v(x: Float, y: Float, z: Float) {
            buffer.addVertex(pose, x, y, z).setColor(r, g, b, a)
        }
        v(x0, y0, z0); v(x0, y0, z0); v(x0, y0, z0); v(x0, y0, z1); v(x0, y1, z0); v(x0, y1, z1); v(x0, y1, z1); v(x0, y0, z1)
        v(x1, y1, z1); v(x1, y0, z1); v(x1, y0, z1); v(x1, y0, z0); v(x1, y1, z1); v(x1, y1, z0); v(x1, y1, z0); v(x1, y0, z0)
        v(x0, y1, z0); v(x0, y0, z0); v(x0, y0, z0); v(x1, y0, z0); v(x0, y0, z1); v(x1, y0, z1); v(x1, y0, z1)
        v(x0, y1, z0); v(x0, y1, z0); v(x0, y1, z1); v(x1, y1, z0); v(x1, y1, z1); v(x1, y1, z1); v(x1, y1, z1)
    }
}
