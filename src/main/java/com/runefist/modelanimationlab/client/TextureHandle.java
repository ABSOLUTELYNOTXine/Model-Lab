package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.runefist.modelanimationlab.ModelAnimationLab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public final class TextureHandle implements AutoCloseable {
    public final Path source;
    public final ResourceLocation location;
    public final int width;
    public final int height;

    private TextureHandle(Path source, ResourceLocation location, int width, int height) {
        this.source = source;
        this.location = location;
        this.width = width;
        this.height = height;
    }

    public static TextureHandle load(Path file) throws Exception {
        try (InputStream input = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(input);
            int width = image.getWidth();
            int height = image.getHeight();
            DynamicTexture texture = new DynamicTexture(image);
            ResourceLocation location = Minecraft.getInstance().getTextureManager()
                    .register(ModelAnimationLab.MOD_ID + "/" + UUID.randomUUID(), texture);
            return new TextureHandle(file, location, width, height);
        }
    }

    public static TextureHandle checkerboard() {
        NativeImage image = new NativeImage(16, 16, false);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                boolean alternate = ((x / 4) + (y / 4)) % 2 == 0;
                image.setPixelRGBA(x, y, alternate ? 0xFFFF00FF : 0xFF202020);
            }
        }
        DynamicTexture texture = new DynamicTexture(image);
        ResourceLocation location = Minecraft.getInstance().getTextureManager()
                .register(ModelAnimationLab.MOD_ID + "/missing-texture", texture);
        return new TextureHandle(null, location, 16, 16);
    }

    @Override
    public void close() {
        Minecraft.getInstance().getTextureManager().release(location);
    }
}
