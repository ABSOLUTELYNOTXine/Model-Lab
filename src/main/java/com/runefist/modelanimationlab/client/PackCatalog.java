package com.runefist.modelanimationlab.client;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

public final class PackCatalog {
    public static final Path ROOT = FMLPaths.CONFIGDIR.get()
            .resolve("model_animation_lab")
            .resolve("packs");

    private PackCatalog() {
    }

    public static List<PackEntry> scan() throws IOException {
        Files.createDirectories(ROOT);
        List<PackEntry> result = new ArrayList<>();
        try (Stream<Path> folders = Files.list(ROOT)) {
            folders.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase()))
                    .forEach(folder -> {
                        Path modelFolder = folder.resolve("model");
                        Path textureFolder = folder.resolve("texture");
                        Path animationFolder = folder.resolve("animations");
                        try {
                            Files.createDirectories(modelFolder);
                            Files.createDirectories(textureFolder);
                            Files.createDirectories(animationFolder);
                            result.add(new PackEntry(folder.getFileName().toString(), folder,
                                    listFiles(modelFolder, ".json"),
                                    listFiles(textureFolder, ".png"),
                                    listFiles(animationFolder, ".json")));
                        } catch (IOException ignored) {
                            result.add(new PackEntry(folder.getFileName().toString(), folder,
                                    List.of(), List.of(), List.of()));
                        }
                    });
        }
        return result;
    }

    private static List<Path> listFiles(Path folder, String suffix) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().endsWith(suffix))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase()))
                    .toList();
        }
    }

    public static LoadedPack loadExternal(String name, Path folder,
                                          List<Path> models, List<Path> animations) {
        return loadExternal(name, folder, models, List.of(), animations);
    }

    public static LoadedPack loadExternal(String name, Path folder, List<Path> models,
                                          List<Path> textures, List<Path> animations) {
        PackEntry entry = new PackEntry(name, folder, models, textures, animations);
        return load(entry);
    }

    public static LoadedPack load(PackEntry entry) {
        List<LoadedModel> models = new ArrayList<>();
        List<BedrockAssets.AnimationClip> clips = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (Path path : entry.models) {
            try {
                BedrockAssets.ModelAsset model = BedrockAssets.loadModel(path);
                models.add(new LoadedModel(path, model));
                for (String warning : model.warnings) warnings.add(path.getFileName() + ": " + warning);
            } catch (Exception exception) {
                warnings.add(path.getFileName() + ": " + safeMessage(exception));
            }
        }

        for (Path path : entry.animations) {
            try {
                BedrockAssets.AnimationFile animationFile = BedrockAssets.loadAnimations(path);
                clips.addAll(animationFile.clips);
                for (String warning : animationFile.warnings) warnings.add(path.getFileName() + ": " + warning);
            } catch (Exception exception) {
                warnings.add(path.getFileName() + ": " + safeMessage(exception));
            }
        }

        if (models.isEmpty()) warnings.add("No valid Bedrock geometry JSON found in model/");
        if (entry.textures.isEmpty()) warnings.add("No PNG texture found in texture/");
        if (clips.isEmpty()) warnings.add("No valid animation clips found in animations/");

        Set<String> knownBones = new HashSet<>();
        for (LoadedModel model : models) {
            for (BedrockAssets.Bone bone : model.model.bones) knownBones.add(bone.name);
        }
        for (BedrockAssets.AnimationClip clip : clips) {
            for (String boneName : clip.tracks.keySet()) {
                if (!knownBones.contains(boneName)) {
                    warnings.add(clip.id + ": animation references unknown bone '" + boneName + "'");
                }
            }
        }

        for (int i = 0; i < clips.size(); i++) {
            for (int j = i + 1; j < clips.size(); j++) {
                if (clips.get(i).id.equals(clips.get(j).id)) {
                    warnings.add("Duplicate animation ID '" + clips.get(i).id + "' in "
                            + clips.get(i).source.getFileName() + " and " + clips.get(j).source.getFileName());
                }
            }
        }

        return new LoadedPack(entry, models, entry.textures, clips, warnings);
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    public static final class PackEntry {
        public final String name;
        public final Path folder;
        public final List<Path> models;
        public final List<Path> textures;
        public final List<Path> animations;

        private PackEntry(String name, Path folder, List<Path> models, List<Path> textures, List<Path> animations) {
            this.name = name;
            this.folder = folder;
            this.models = models;
            this.textures = textures;
            this.animations = animations;
        }
    }

    public static final class LoadedModel {
        public final Path source;
        public final BedrockAssets.ModelAsset model;

        private LoadedModel(Path source, BedrockAssets.ModelAsset model) {
            this.source = source;
            this.model = model;
        }
    }

    public static final class LoadedPack {
        public final PackEntry entry;
        public final List<LoadedModel> models;
        public final List<Path> textures;
        public final List<BedrockAssets.AnimationClip> clips;
        public final List<String> warnings;

        private LoadedPack(PackEntry entry, List<LoadedModel> models, List<Path> textures,
                           List<BedrockAssets.AnimationClip> clips, List<String> warnings) {
            this.entry = entry;
            this.models = models;
            this.textures = textures;
            this.clips = clips;
            this.warnings = warnings;
        }
    }
}
