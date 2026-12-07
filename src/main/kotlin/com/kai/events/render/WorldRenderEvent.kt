package com.kai.events.render

import com.kai.api.event.KaiEvent
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf

/**
 * Posted every frame while the world is drawn (Fabric API's LevelRenderEvents.COLLECT_SUBMITS), to draw
 * waypoints in the world with [com.kai.utils.render.WorldRender].
 */
class WorldRenderEvent(
    val poseStack: PoseStack,
    val collector: SubmitNodeCollector,
    val cameraPos: Vec3,
    val cameraRotation: Quaternionf,
    val partialTicks: Float,
) : KaiEvent()
