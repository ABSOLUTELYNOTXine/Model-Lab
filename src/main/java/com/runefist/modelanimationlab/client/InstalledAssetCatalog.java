package com.runefist.modelanimationlab.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Enumerates previewable assets already exposed by Minecraft's resource manager.
 * This includes mod namespaces and active resource packs without requiring pack authors
 * to copy or register anything manually.
 */
public final class InstalledAssetCatalog {
    private static final Path CACHE_ROOT = FMLPaths.CONFIGDIR.get()
            .resolve("model_animation_lab")
            .resolve("installed_cache");

    private InstalledAssetCatalog() {
    }

    public static List<NamespaceEntry> scan() {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        Map<ResourceLocation, Resource> resources = manager.listResources("", InstalledAssetCatalog::isPreviewAsset);
        Map<String, NamespaceBuilder> grouped = new TreeMap<>();

        for (ResourceLocation location : resources.keySet()) {
            NamespaceBuilder builder = grouped.computeIfAbsent(location.getNamespace(), NamespaceBuilder::new);
            String path = location.getPath();
            if (path.endsWith(".geo.json")) {
                builder.models.add(location);
            } else if (path.endsWith(".animation.json")) {
                builder.animations.add(location);
            } else if (path.startsWith("textures/") && path.endsWith(".png")) {
                builder.textures.add(location);
            }
        }

        List<NamespaceEntry> result = new ArrayList<>();
        for (NamespaceBuilder builder : grouped.values()) {
            builder.models.sort(Comparator.comparing(ResourceLocation::getPath));
            builder.animations.sort(Comparator.comparing(ResourceLocation::getPath));
            builder.textures.sort(Comparator.comparing(ResourceLocation::getPath));
            result.add(new NamespaceEntry(builder.namespace, builder.models, builder.animations, builder.textures));
        }
        return result;
    }

    private static boolean isPreviewAsset(ResourceLocation location) {
        String path = location.getPath().toLowerCase();
        return path.endsWith(".geo.json")
                || path.endsWith(".animation.json")
                || (path.startsWith("textures/") && path.endsWith(".png"));
    }

    public static PackCatalog.LoadedPack materialize(NamespaceEntry entry) throws IOException {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        Path root = CACHE_ROOT.resolve(entry.namespace.replaceAll("[^A-Za-z0-9_.-]", "_"));
        Path modelFolder = root.resolve("model");
        Path animationFolder = root.resolve("animations");
        clearDirectory(modelFolder);
        clearDirectory(animationFolder);
        Files.createDirectories(modelFolder);
        Files.createDirectories(animationFolder);

        List<Path> modelFiles = new ArrayList<>();
        List<Path> animationFiles = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (ResourceLocation location : entry.models) {
            try {
                Path target = modelFolder.resolve(flatName(location));
                copyResource(manager, location, target);
                modelFiles.add(target);
            } catch (IOException exception) {
                warnings.add(location + ": " + safeMessage(exception));
            }
        }
        for (ResourceLocation location : entry.animations) {
            try {
                Path target = animationFolder.resolve(flatName(location));
                copyResource(manager, location, target);
                animationFiles.add(target);
            } catch (IOException exception) {
                warnings.add(location + ": " + safeMessage(exception));
            }
        }

        PackCatalog.LoadedPack pack = PackCatalog.loadExternal(entry.namespace, root, modelFiles, animationFiles);
        pack.warnings.addAll(warnings);
        if (entry.models.isEmpty()) {
            pack.warnings.add("This namespace has no Bedrock .geo.json model; textures can still be inspected");
        }
        if (entry.animations.isEmpty()) {
            pack.warnings.add("This namespace has no Bedrock .animation.json files");
        }
        return pack;
    }

    private static String flatName(ResourceLocation location) {
        return location.getPath().replace('/', '_');
    }

    private static void copyResource(ResourceManager manager, ResourceLocation location, Path target) throws IOException {
        Resource resource = manager.getResource(location)
                .orElseThrow(() -> new IOException("Resource disappeared during scan"));
        try (InputStream input = resource.open()) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void clearDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    private static final class NamespaceBuilder {
        private final String namespace;
        private final List<ResourceLocation> models = new ArrayList<>();
        private final List<ResourceLocation> animations = new ArrayList<>();
        private final List<ResourceLocation> textures = new ArrayList<>();

        private NamespaceBuilder(String namespace) {
            this.namespace = namespace;
        }
    }

    public static final class NamespaceEntry {
        public final String namespace;
        public final List<ResourceLocation> models;
        public final List<ResourceLocation> animations;
        public final List<ResourceLocation> textures;

        private NamespaceEntry(String namespace, List<ResourceLocation> models,
                               List<ResourceLocation> animations, List<ResourceLocation> textures) {
            this.namespace = namespace;
            this.models = List.copyOf(models);
            this.animations = List.copyOf(animations);
            this.textures = List.copyOf(textures);
        }
    }
}
