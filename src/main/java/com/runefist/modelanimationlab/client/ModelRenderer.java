package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.Map;

public final class ModelRenderer {
    private ModelRenderer() {
    }

    public static void renderInGui(GuiGraphics gui, BedrockAssets.ModelAsset model, ResourceLocation texture,
                                  Map<String, AnimationPlayer.Transform> animation, int x, int y,
                                  int width, int height, float yaw, float pitch, float zoom) {
        if (model == null || model.bounds.isEmpty()) return;
        PoseStack guiPose = gui.pose();
        gui.flush();

        float maxHorizontal = (float) Math.max(model.bounds.width(), model.bounds.depth());
        float scale = Math.min(width / Math.max(1.0f, maxHorizontal * 1.45f),
                height / Math.max(1.0f, (float) model.bounds.height() * 1.45f));
        scale = Math.max(0.05f, Math.min(32.0f, scale * zoom));

        guiPose.pushPose();
        guiPose.translate(x + width * 0.5f, y + height * 0.53f, 180.0f);
        guiPose.mulPose(Axis.YP.rotationDegrees(yaw));
        guiPose.mulPose(Axis.XP.rotationDegrees(pitch));
        guiPose.scale(scale, -scale, scale);
        guiPose.translate(-model.bounds.centerX(), -model.bounds.centerY(), -model.bounds.centerZ());

        renderGeometry(guiPose, model, texture, animation, LightTexture.FULL_BRIGHT);
        guiPose.popPose();
        gui.flush();
    }

    public static void renderInWorld(PoseStack pose, BedrockAssets.ModelAsset model, ResourceLocation texture,
                                     Map<String, AnimationPlayer.Transform> animation, float yaw) {
        if (model == null || model.bounds.isEmpty()) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        // Bedrock geometry is already Y-up; do not invert it a second time.
        pose.scale(1.0f / 16.0f, 1.0f / 16.0f, 1.0f / 16.0f);
        pose.translate(-model.bounds.centerX(), -model.bounds.minY, -model.bounds.centerZ());
        renderGeometry(pose, model, texture, animation, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void renderGeometry(PoseStack pose, BedrockAssets.ModelAsset model, ResourceLocation texture,
                                       Map<String, AnimationPlayer.Transform> animation, int light) {
        Minecraft minecraft = Minecraft.getInstance();
        RenderType renderType = RenderType.entityCutoutNoCull(texture);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(renderType);

        for (BedrockAssets.Bone root : model.roots) {
            renderBone(pose, consumer, root, BedrockAssets.Vec3.ZERO, model, animation, light);
        }

        buffers.endBatch(renderType);
    }

    private static void renderBone(PoseStack pose, VertexConsumer consumer, BedrockAssets.Bone bone,
                                   BedrockAssets.Vec3 parentPivot, BedrockAssets.ModelAsset model,
                                   Map<String, AnimationPlayer.Transform> animation, int light) {
        if (bone.neverRender) return;

        AnimationPlayer.Transform transform = animation.get(bone.name);
        BedrockAssets.Vec3 position = transform == null ? BedrockAssets.Vec3.ZERO : transform.position;
        BedrockAssets.Vec3 rotation = transform == null ? BedrockAssets.Vec3.ZERO : transform.rotation;
        BedrockAssets.Vec3 scale = transform == null ? BedrockAssets.Vec3.ONE : transform.scale;

        pose.pushPose();
        pose.translate(
                bone.pivot.x - parentPivot.x + position.x,
                bone.pivot.y - parentPivot.y + position.y,
                bone.pivot.z - parentPivot.z + position.z
        );
        pose.mulPose(Axis.ZP.rotationDegrees((float) (bone.rotation.z + rotation.z)));
        pose.mulPose(Axis.YP.rotationDegrees((float) (bone.rotation.y + rotation.y)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (bone.rotation.x + rotation.x)));
        pose.scale((float) scale.x, (float) scale.y, (float) scale.z);

        for (BedrockAssets.Cube cube : bone.cubes) {
            renderCube(pose, consumer, cube, bone.pivot, model.textureWidth, model.textureHeight, light);
        }
        for (BedrockAssets.Bone child : bone.children) {
            renderBone(pose, consumer, child, bone.pivot, model, animation, light);
        }
        pose.popPose();
    }

    private static void renderCube(PoseStack pose, VertexConsumer consumer, BedrockAssets.Cube cube,
                                   BedrockAssets.Vec3 bonePivot, int textureWidth, int textureHeight, int light) {
        pose.pushPose();
        pose.translate(cube.pivot.x - bonePivot.x, cube.pivot.y - bonePivot.y, cube.pivot.z - bonePivot.z);
        pose.mulPose(Axis.ZP.rotationDegrees((float) cube.rotation.z));
        pose.mulPose(Axis.YP.rotationDegrees((float) cube.rotation.y));
        pose.mulPose(Axis.XP.rotationDegrees((float) cube.rotation.x));
        pose.translate(cube.origin.x - cube.pivot.x, cube.origin.y - cube.pivot.y, cube.origin.z - cube.pivot.z);

        float inflate = cube.inflate;
        float x0 = -inflate;
        float y0 = -inflate;
        float z0 = -inflate;
        float x1 = (float) cube.size.x + inflate;
        float y1 = (float) cube.size.y + inflate;
        float z1 = (float) cube.size.z + inflate;

        float u = cube.boxUv[0];
        float v = cube.boxUv[1];
        float w = (float) cube.size.x;
        float h = (float) cube.size.y;
        float d = (float) cube.size.z;

        drawFace(pose, consumer, cube, "south",
                new float[][]{{x0,y1,z1},{x1,y1,z1},{x1,y0,z1},{x0,y0,z1}},
                new float[]{0,0,1}, u+d, v+d, w, h, textureWidth, textureHeight, light);
        drawFace(pose, consumer, cube, "north",
                new float[][]{{x1,y1,z0},{x0,y1,z0},{x0,y0,z0},{x1,y0,z0}},
                new float[]{0,0,-1}, u+d+w+d, v+d, w, h, textureWidth, textureHeight, light);
        drawFace(pose, consumer, cube, "east",
                new float[][]{{x1,y1,z1},{x1,y1,z0},{x1,y0,z0},{x1,y0,z1}},
                new float[]{1,0,0}, u, v+d, d, h, textureWidth, textureHeight, light);
        drawFace(pose, consumer, cube, "west",
                new float[][]{{x0,y1,z0},{x0,y1,z1},{x0,y0,z1},{x0,y0,z0}},
                new float[]{-1,0,0}, u+d+w, v+d, d, h, textureWidth, textureHeight, light);
        drawFace(pose, consumer, cube, "up",
                new float[][]{{x0,y1,z0},{x1,y1,z0},{x1,y1,z1},{x0,y1,z1}},
                new float[]{0,1,0}, u+d, v, w, d, textureWidth, textureHeight, light);
        drawFace(pose, consumer, cube, "down",
                new float[][]{{x0,y0,z1},{x1,y0,z1},{x1,y0,z0},{x0,y0,z0}},
                new float[]{0,-1,0}, u+d+w, v, w, d, textureWidth, textureHeight, light);

        pose.popPose();
    }

    private static void drawFace(PoseStack pose, VertexConsumer consumer, BedrockAssets.Cube cube,
                                 String faceName, float[][] points, float[] normal,
                                 float fallbackU, float fallbackV, float fallbackWidth, float fallbackHeight,
                                 int textureWidth, int textureHeight, int light) {
        BedrockAssets.FaceUV face = cube.faceUvs.get(faceName);
        float u0 = face == null ? fallbackU : face.u;
        float v0 = face == null ? fallbackV : face.v;
        float width = face == null || face.width == 0 ? fallbackWidth : face.width;
        float height = face == null || face.height == 0 ? fallbackHeight : face.height;

        // Bedrock PNG UV origin is the upper-left corner of the atlas.
        float[][] uv = {
                {u0 / textureWidth, v0 / textureHeight},
                {(u0 + width) / textureWidth, v0 / textureHeight},
                {(u0 + width) / textureWidth, (v0 + height) / textureHeight},
                {u0 / textureWidth, (v0 + height) / textureHeight}
        };
        if (cube.mirror) {
            for (float[] coordinate : uv) {
                coordinate[0] = (2.0f * u0 + width) / textureWidth - coordinate[0];
            }
        }

        PoseStack.Pose current = pose.last();
        Matrix4f matrix = current.pose();
        Matrix3f normalMatrix = current.normal();
        for (int i = 0; i < 4; i++) {
            consumer.vertex(matrix, points[i][0], points[i][1], points[i][2])
                    .color(255, 255, 255, 255)
                    .uv(uv[i][0], uv[i][1])
                    .overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light)
                    .normal(normalMatrix, normal[0], normal[1], normal[2])
                    .endVertex();
        }
    }
}
