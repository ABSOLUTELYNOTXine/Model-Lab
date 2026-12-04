package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.runefist.modelanimationlab.ModelAnimationLab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public final class TextureHandle implements AutoCloseable {
    public final Path source;
    public final ResourceLocation location;
    public final int width;
    public final int height;
    public final String displayName;
    private final boolean managed;

    private TextureHandle(Path source, ResourceLocation location, int width, int height,
                          String displayName, boolean managed) {
        this.source = source;
        this.location = location;
        this.width = width;
        this.height = height;
        this.displayName = displayName;
        this.managed = managed;
    }

    public static TextureHandle load(Path file) throws Exception {
        try (InputStream input = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(input);
            int width = image.getWidth();
            int height = image.getHeight();
            DynamicTexture texture = new DynamicTexture(image);
            ResourceLocation location = Minecraft.getInstance().getTextureManager()
                    .register(ModelAnimationLab.MOD_ID + "/" + UUID.randomUUID(), texture);
            return new TextureHandle(file, location, width, height, file.getFileName().toString(), true);
        }
    }

    public static TextureHandle load(ResourceLocation resourceLocation) throws Exception {
        Resource resource = Minecraft.getInstance().getResourceManager().getResource(resourceLocation)
                .orElseThrow(() -> new java.io.IOException("Missing resource " + resourceLocation));
        try (InputStream input = resource.open()) {
            NativeImage image = NativeImage.read(input);
            int width = image.getWidth();
            int height = image.getHeight();
            image.close();
            return new TextureHandle(null, resourceLocation, width, height,
                    resourceLocation.getNamespace() + ":" + resourceLocation.getPath(), false);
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
        return new TextureHandle(null, location, 16, 16, "missing-texture", true);
    }

    @Override
    public void close() {
        if (managed) Minecraft.getInstance().getTextureManager().release(location);
    }
}
