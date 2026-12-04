package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.runefist.modelanimationlab.ModelAnimationLab;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
        if (minecraft.player == null || minecraft.level == null || nextModel == null) return;

        float playerYaw = minecraft.player.getYRot();
        double radians = Math.toRadians(playerYaw);
        Vec3 forward = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
        double halfModelLength = Math.max(nextModel.bounds.width(), nextModel.bounds.depth()) / 32.0;
        double previewDistance = Math.max(4.0, halfModelLength + 2.0);
        Vec3 destination = minecraft.player.position().add(forward.scale(previewDistance));

        // Use horizontal facing only, then find the block surface below the preview.
        Vec3 rayStart = new Vec3(destination.x, minecraft.player.getY() + 24.0, destination.z);
        Vec3 rayEnd = new Vec3(destination.x, minecraft.player.getY() - 48.0, destination.z);
        BlockHitResult floor = minecraft.level.clip(new ClipContext(
                rayStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, minecraft.player
        ));
        double floorY = floor.getType() == HitResult.Type.BLOCK
                ? floor.getLocation().y
                : minecraft.player.getY();

        position = new Vec3(destination.x, floorY, destination.z);
        dimension = minecraft.level.dimension();

        // The source model faces local -Z. Rotate it to face the player's heading.
        yaw = playerYaw + 180.0f;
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
