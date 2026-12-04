package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.runefist.modelanimationlab.ModelAnimationLab;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

@Mod.EventBusSubscriber(modid = ModelAnimationLab.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class WorldPreviewRenderer {
    private static BedrockAssets.ModelAsset model;
    private static TextureHandle texture;
    private static Vec3 position;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
    private static float yaw;
    private static AnimationPlayer player;

    private WorldPreviewRenderer() {
    }

    public static void spawn(BedrockAssets.ModelAsset nextModel, TextureHandle nextTexture,
                             AnimationPlayer animationPlayer) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;
        Vec3 look = minecraft.player.getLookAngle();
        position = minecraft.player.position().add(look.scale(2.8)).add(0, 0.1, 0);
        dimension = minecraft.level.dimension();
        yaw = minecraft.player.getYRot();
        model = nextModel;
        texture = nextTexture;
        player = animationPlayer;
    }

    public static void clear() {
        model = null;
        texture = null;
        position = null;
        dimension = null;
        player = null;
    }

    public static boolean isActive() {
        return model != null && texture != null && position != null;
    }

    @SubscribeEvent
    public static void renderWorldPreview(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !isActive()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.dimension().equals(dimension)) return;

        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
        ModelRenderer.renderInWorld(pose, model, texture.location,
                player == null ? Map.of() : player.samplePose(), yaw);
        pose.popPose();
    }
}
