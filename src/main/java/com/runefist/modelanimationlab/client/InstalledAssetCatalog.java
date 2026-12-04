package com.runefist.modelanimationlab.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.locating.IModFile;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.stream.Stream;

/**
 * Indexes previewable resources from the actual loaded mod files first, then
 * overlays the active Minecraft ResourceManager view so resource packs are included.
 */
public final class InstalledAssetCatalog {
    private static final Path CACHE_ROOT = FMLPaths.CONFIGDIR.get()
            .resolve("model_animation_lab")
            .resolve("installed_cache");

    private InstalledAssetCatalog() {
    }

    public static List<NamespaceEntry> scan() {
        Map<String, NamespaceBuilder> grouped = new TreeMap<>();

        ModList.get().forEachModFile(modFile -> {
            try {
                scanModFile(modFile, grouped);
            } catch (Exception ignored) {
                // One unusual mod container must not hide every other installed mod.
            }
        });

        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        for (String namespace : manager.getNamespaces()) {
            grouped.computeIfAbsent(namespace, NamespaceBuilder::new);
        }

        // The manager includes enabled resource packs and the final resource selected
        // for a location. Overlay those entries on the direct JAR index.
        try {
            Map<ResourceLocation, Resource> resources = manager.listResources("", InstalledAssetCatalog::isPreviewAsset);
            for (ResourceLocation location : resources.keySet()) {
                NamespaceBuilder builder = grouped.computeIfAbsent(location.getNamespace(), NamespaceBuilder::new);
                builder.resources.put(location, AssetResource.fromManager(location));
            }
        } catch (RuntimeException ignored) {
            // Direct mod-file indexing remains available if a pack implementation rejects an empty prefix.
        }

        // Some ResourceManager implementations expect a non-empty prefix for image paths.
        try {
            Map<ResourceLocation, Resource> textures = manager.listResources("textures",
                    location -> location.getPath().toLowerCase().endsWith(".png"));
            for (ResourceLocation location : textures.keySet()) {
                NamespaceBuilder builder = grouped.computeIfAbsent(location.getNamespace(), NamespaceBuilder::new);
                builder.resources.put(location, AssetResource.fromManager(location));
            }
        } catch (RuntimeException ignored) {
            // The JAR scan already supplied installed mod textures.
        }

        List<NamespaceEntry> result = new ArrayList<>();
        for (NamespaceBuilder builder : grouped.values()) {
            List<AssetResource> models = new ArrayList<>();
            List<AssetResource> animations = new ArrayList<>();
            List<AssetResource> textures = new ArrayList<>();

            for (AssetResource asset : builder.resources.values()) {
                String name = asset.location.getPath().toLowerCase();
                if (name.endsWith(".geo.json")) models.add(asset);
                else if (name.endsWith(".animation.json")) animations.add(asset);
                else if (name.endsWith(".png")) textures.add(asset);
            }

            Comparator<AssetResource> order = Comparator.comparing(asset -> asset.location.getPath());
            models.sort(order);
            animations.sort(order);
            textures.sort(order);
            result.add(new NamespaceEntry(builder.namespace, models, animations, textures));
        }
        return result;
    }

    private static void scanModFile(IModFile modFile, Map<String, NamespaceBuilder> grouped) throws IOException {
        Path container = modFile.getFilePath();
        if (container == null) return;

        if (Files.isDirectory(container)) {
            Path assets = container.resolve("assets");
            if (!Files.isDirectory(assets)) return;
            try (Stream<Path> files = Files.walk(assets)) {
                files.filter(Files::isRegularFile).forEach(file -> {
                    String relative = assets.relativize(file).toString().replace('\\', '/');
                    addContainerEntry(container, file, null, "assets/" + relative, grouped);
                });
            }
            return;
        }

        if (!Files.isRegularFile(container)) return;
        try (ZipFile zip = new ZipFile(container.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                addContainerEntry(container, null, entry.getName(), entry.getName(), grouped);
            }
        }
    }

    private static void addContainerEntry(Path container, Path directFile, String zipEntry,
                                          String candidate, Map<String, NamespaceBuilder> grouped) {
        if (!candidate.startsWith("assets/")) return;
        String relative = candidate.substring("assets/".length());
        int separator = relative.indexOf('/');
        if (separator <= 0 || separator == relative.length() - 1) return;

        String namespace = relative.substring(0, separator);
        String resourcePath = relative.substring(separator + 1);
        ResourceLocation location = ResourceLocation.tryBuild(namespace, resourcePath);
        if (location == null || !isPreviewAsset(location)) return;

        NamespaceBuilder builder = grouped.computeIfAbsent(namespace, NamespaceBuilder::new);
        builder.resources.putIfAbsent(location, AssetResource.fromContainer(location, container, directFile, zipEntry));
    }

    private static boolean isPreviewAsset(ResourceLocation location) {
        String path = location.getPath().toLowerCase();
        return path.endsWith(".geo.json")
                || path.endsWith(".animation.json")
                || path.endsWith(".png");
    }

    public static LoadedNamespace materialize(NamespaceEntry entry) throws IOException {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        Path root = CACHE_ROOT.resolve(entry.namespace.replaceAll("[^A-Za-z0-9_.-]", "_"));
        Path modelFolder = root.resolve("model");
        Path animationFolder = root.resolve("animations");
        Path textureFolder = root.resolve("texture");

        clearDirectory(modelFolder);
        clearDirectory(animationFolder);
        clearDirectory(textureFolder);
        Files.createDirectories(modelFolder);
        Files.createDirectories(animationFolder);
        Files.createDirectories(textureFolder);

        List<Path> modelFiles = copyAssets(manager, entry.models, modelFolder);
        List<Path> animationFiles = copyAssets(manager, entry.animations, animationFolder);
        List<Path> textureFiles = copyAssets(manager, entry.textures, textureFolder);

        PackCatalog.LoadedPack pack = PackCatalog.loadExternal(
                entry.namespace, root, modelFiles, textureFiles, animationFiles
        );
        return new LoadedNamespace(pack, textureFiles);
    }

    private static List<Path> copyAssets(ResourceManager manager, List<AssetResource> assets,
                                         Path destination) throws IOException {
        List<Path> result = new ArrayList<>();
        for (AssetResource asset : assets) {
            Path target = destination.resolve(flatName(asset.location));
            try {
                asset.copyTo(manager, target);
                result.add(target);
            } catch (IOException exception) {
                // Keep scanning the rest of the namespace when one corrupt entry fails.
            }
        }
        return result;
    }

    private static String flatName(ResourceLocation location) {
        return location.getPath().replace('/', '_');
    }

    private static void clearDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static final class NamespaceBuilder {
        private final String namespace;
        private final Map<ResourceLocation, AssetResource> resources = new LinkedHashMap<>();

        private NamespaceBuilder(String namespace) {
            this.namespace = namespace;
        }
    }

    private static final class AssetResource {
        private final ResourceLocation location;
        private final Path container;
        private final Path directFile;
        private final String zipEntry;
        private final boolean fromManager;

        private AssetResource(ResourceLocation location, Path container, Path directFile,
                              String zipEntry, boolean fromManager) {
            this.location = location;
            this.container = container;
            this.directFile = directFile;
            this.zipEntry = zipEntry;
            this.fromManager = fromManager;
        }

        private static AssetResource fromManager(ResourceLocation location) {
            return new AssetResource(location, null, null, null, true);
        }

        private static AssetResource fromContainer(ResourceLocation location, Path container,
                                                   Path directFile, String zipEntry) {
            return new AssetResource(location, container, directFile, zipEntry, false);
        }

        private void copyTo(ResourceManager manager, Path target) throws IOException {
            Files.createDirectories(target.getParent());
            if (fromManager) {
                Resource resource = manager.getResource(location)
                        .orElseThrow(() -> new IOException("Resource disappeared during scan: " + location));
                try (InputStream input = resource.open()) {
                    Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            }
            if (directFile != null) {
                Files.copy(directFile, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
            if (container == null || zipEntry == null) {
                throw new IOException("No source container for " + location);
            }
            try (ZipFile zip = new ZipFile(container.toFile())) {
                ZipEntry entry = zip.getEntry(zipEntry);
                if (entry == null) throw new IOException("Missing JAR entry " + zipEntry);
                try (InputStream input = zip.getInputStream(entry)) {
                    Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    public static final class NamespaceEntry {
        public final String namespace;
        public final List<AssetResource> models;
        public final List<AssetResource> animations;
        public final List<AssetResource> textures;

        private NamespaceEntry(String namespace, List<AssetResource> models,
                               List<AssetResource> animations, List<AssetResource> textures) {
            this.namespace = namespace;
            this.models = List.copyOf(models);
            this.animations = List.copyOf(animations);
            this.textures = List.copyOf(textures);
        }
    }

    public static final class LoadedNamespace {
        public final PackCatalog.LoadedPack pack;
        public final List<Path> textures;

        private LoadedNamespace(PackCatalog.LoadedPack pack, List<Path> textures) {
            this.pack = pack;
            this.textures = List.copyOf(textures);
        }
    }
}
