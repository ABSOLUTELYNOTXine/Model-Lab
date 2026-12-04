package com.runefist.modelanimationlab.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BedrockAssets {
    private BedrockAssets() {
    }

    public static ModelAsset loadModel(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonArray geometries = root.getAsJsonArray("minecraft:geometry");
            if (geometries == null || geometries.isEmpty()) {
                throw new IOException("Missing minecraft:geometry array");
            }

            JsonObject geometry = geometries.get(0).getAsJsonObject();
            JsonObject description = geometry.getAsJsonObject("description");
            if (description == null) {
                throw new IOException("Geometry is missing description");
            }

            int textureWidth = getInt(description, "texture_width", 64);
            int textureHeight = getInt(description, "texture_height", 64);
            String identifier = getString(description, "identifier", file.getFileName().toString());
            JsonArray boneJson = geometry.getAsJsonArray("bones");
            if (boneJson == null) {
                throw new IOException("Geometry is missing bones");
            }

            List<Bone> allBones = new ArrayList<>();
            Map<String, Bone> byName = new LinkedHashMap<>();
            List<String> warnings = new ArrayList<>();

            for (JsonElement element : boneJson) {
                JsonObject object = element.getAsJsonObject();
                String name = getString(object, "name", "unnamed_bone");
                if (byName.containsKey(name)) {
                    warnings.add("Duplicate bone name: " + name);
                    continue;
                }

                Bone bone = new Bone(
                        name,
                        getString(object, "parent", null),
                        readVector(object.get("pivot"), Vec3.ZERO),
                        readVector(object.get("rotation"), Vec3.ZERO),
                        getBoolean(object, "neverRender", false)
                );

                JsonArray cubes = object.getAsJsonArray("cubes");
                if (cubes != null) {
                    for (JsonElement cubeElement : cubes) {
                        JsonObject cubeJson = cubeElement.getAsJsonObject();
                        Vec3 origin = readVector(cubeJson.get("origin"), Vec3.ZERO);
                        Vec3 size = readVector(cubeJson.get("size"), Vec3.ZERO);
                        if (size.x < 0 || size.y < 0 || size.z < 0
                                || (size.x == 0 && size.y == 0 && size.z == 0)) {
                            warnings.add("Skipped invalid cube dimensions in bone " + name);
                            continue;
                        }
                        Map<String, FaceUV> faceUvs = readFaceUvs(cubeJson.get("uv"));
                        float[] boxUv = readBoxUv(cubeJson.get("uv"));
                        bone.cubes.add(new Cube(
                                origin,
                                size,
                                readVector(cubeJson.get("pivot"), bone.pivot),
                                readVector(cubeJson.get("rotation"), Vec3.ZERO),
                                getFloat(cubeJson, "inflate", 0.0f),
                                getBoolean(cubeJson, "mirror", false),
                                boxUv,
                                faceUvs
                        ));
                    }
                }

                if (object.has("poly_mesh")) {
                    warnings.add("Bone " + name + " contains poly_mesh, which is not supported by the first renderer");
                }

                allBones.add(bone);
                byName.put(name, bone);
            }

            List<Bone> roots = new ArrayList<>();
            for (Bone bone : allBones) {
                Bone parent = bone.parentName == null ? null : byName.get(bone.parentName);
                if (parent == null) {
                    if (bone.parentName != null) {
                        warnings.add("Missing parent bone '" + bone.parentName + "' for " + bone.name);
                    }
                    roots.add(bone);
                } else {
                    parent.children.add(bone);
                }
            }

            Bounds bounds = Bounds.fromBones(allBones);
            if (bounds.isEmpty()) {
                warnings.add("Model has no renderable cubes");
            }
            return new ModelAsset(identifier, textureWidth, textureHeight, roots, allBones, bounds, warnings);
        } catch (RuntimeException exception) {
            throw new IOException("Invalid Bedrock geometry: " + exception.getMessage(), exception);
        }
    }

    public static AnimationFile loadAnimations(Path file) throws IOException {
        List<AnimationClip> clips = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        try (Reader reader = Files.newBufferedReader(file)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject animations = root.getAsJsonObject("animations");
            if (animations == null) {
                throw new IOException("Missing animations object");
            }

            for (Map.Entry<String, JsonElement> entry : animations.entrySet()) {
                String id = entry.getKey();
                JsonObject animation = entry.getValue().getAsJsonObject();
                float duration = getFloat(animation, "animation_length", 0.0f);
                boolean looping = false;
                if (animation.has("loop")) {
                    JsonElement loop = animation.get("loop");
                    looping = loop.isJsonPrimitive() && loop.getAsJsonPrimitive().isBoolean()
                            ? loop.getAsBoolean()
                            : loop.isJsonPrimitive() && "loop".equalsIgnoreCase(loop.getAsString());
                }

                Map<String, BoneTrack> tracks = new LinkedHashMap<>();
                JsonObject bones = animation.getAsJsonObject("bones");
                if (bones != null) {
                    for (Map.Entry<String, JsonElement> boneEntry : bones.entrySet()) {
                        JsonObject boneObject = boneEntry.getValue().getAsJsonObject();
                        BoneTrack track = new BoneTrack(
                                parseChannel(boneObject.get("rotation"), "rotation", id, boneEntry.getKey(), warnings),
                                parseChannel(boneObject.get("position"), "position", id, boneEntry.getKey(), warnings),
                                parseChannel(boneObject.get("scale"), "scale", id, boneEntry.getKey(), warnings)
                        );
                        tracks.put(boneEntry.getKey(), track);
                        duration = Math.max(duration, track.maxTime());
                    }
                }

                if (duration <= 0.0f && tracks.isEmpty()) {
                    duration = 1.0f;
                    warnings.add(id + ": no positive animation_length or usable bone tracks; using 1 second");
                }
                clips.add(new AnimationClip(id, duration, looping, tracks, file));
            }
        } catch (RuntimeException exception) {
            throw new IOException("Invalid Bedrock animation JSON: " + exception.getMessage(), exception);
        }
        return new AnimationFile(clips, warnings);
    }

    private static Channel parseChannel(JsonElement element, String channelName, String animation,
                                        String bone, List<String> warnings) {
        if (element == null || element.isJsonNull()) {
            return Channel.EMPTY;
        }

        List<Keyframe> keyframes = new ArrayList<>();
        if (element.isJsonArray()) {
            Vec3 value = readVector(element, defaultFor(channelName));
            keyframes.add(new Keyframe(0.0f, value, value, Interpolation.LINEAR));
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                float time;
                try {
                    time = Float.parseFloat(entry.getKey());
                } catch (NumberFormatException ignored) {
                    warnings.add(animation + " / " + bone + " / " + channelName
                            + ": ignored non-numeric key '" + entry.getKey() + "'");
                    continue;
                }

                JsonElement valueElement = entry.getValue();
                Vec3 pre;
                Vec3 post;
                Interpolation interpolation = Interpolation.LINEAR;
                if (valueElement.isJsonArray()) {
                    pre = post = readVector(valueElement, defaultFor(channelName));
                } else if (valueElement.isJsonObject()) {
                    JsonObject valueObject = valueElement.getAsJsonObject();
                    JsonElement preElement = valueObject.get("pre");
                    JsonElement postElement = valueObject.get("post");
                    if (preElement == null && postElement == null && valueObject.has("vector")) {
                        preElement = postElement = valueObject.get("vector");
                    }
                    if (preElement == null && postElement == null) {
                        warnings.add(animation + " / " + bone + " / " + channelName
                                + ": expression/object keyframe is unsupported");
                        continue;
                    }
                    post = readVector(postElement != null ? postElement : preElement, defaultFor(channelName));
                    pre = readVector(preElement != null ? preElement : postElement, post);
                    String mode = getString(valueObject, "lerp_mode", "linear");
                    interpolation = switch (mode.toLowerCase()) {
                        case "step" -> Interpolation.STEP;
                        case "catmullrom" -> Interpolation.CATMULLROM;
                        default -> Interpolation.LINEAR;
                    };
                } else {
                    warnings.add(animation + " / " + bone + " / " + channelName
                            + ": expression keyframe is unsupported");
                    continue;
                }
                keyframes.add(new Keyframe(time, pre, post, interpolation));
            }
        } else {
            warnings.add(animation + " / " + bone + " / " + channelName + ": unsupported channel format");
        }

        keyframes.sort((a, b) -> Float.compare(a.time, b.time));
        return keyframes.isEmpty() ? Channel.EMPTY : new Channel(keyframes);
    }

    private static Vec3 defaultFor(String channel) {
        return "scale".equals(channel) ? Vec3.ONE : Vec3.ZERO;
    }

    private static Map<String, FaceUV> readFaceUvs(JsonElement element) {
        Map<String, FaceUV> result = new LinkedHashMap<>();
        if (element == null || !element.isJsonObject()) {
            return result;
        }
        JsonObject object = element.getAsJsonObject();
        for (String face : List.of("north", "south", "east", "west", "up", "down")) {
            if (!object.has(face) || !object.get(face).isJsonObject()) continue;
            JsonObject uv = object.getAsJsonObject(face);
            JsonElement uvElement = uv.get("uv");
            JsonElement sizeElement = uv.get("uv_size");
            if (uvElement == null || !uvElement.isJsonArray()) continue;
            Vec3 position = readVector2(uvElement, Vec3.ZERO);
            Vec3 size = sizeElement == null ? Vec3.ZERO : readVector2(sizeElement, Vec3.ZERO);
            result.put(face, new FaceUV((float) position.x, (float) position.y, (float) size.x, (float) size.y));
        }
        return result;
    }

    private static float[] readBoxUv(JsonElement element) {
        if (element != null && element.isJsonArray() && element.getAsJsonArray().size() >= 2) {
            JsonArray array = element.getAsJsonArray();
            return new float[]{array.get(0).getAsFloat(), array.get(1).getAsFloat()};
        }
        return new float[]{0, 0};
    }

    private static Vec3 readVector(JsonElement element, Vec3 fallback) {
        if (element == null || element.isJsonNull()) return fallback;
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            if (array.size() >= 3) {
                return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
            }
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("x") && object.has("y") && object.has("z")) {
                return new Vec3(object.get("x").getAsDouble(), object.get("y").getAsDouble(), object.get("z").getAsDouble());
            }
        }
        return fallback;
    }

    private static Vec3 readVector2(JsonElement element, Vec3 fallback) {
        if (element == null || !element.isJsonArray()) return fallback;
        JsonArray array = element.getAsJsonArray();
        if (array.size() < 2) return fallback;
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), 0);
    }

    private static String getString(JsonObject object, String key, String fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : fallback;
    }

    private static float getFloat(JsonObject object, String key, float fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsFloat() : fallback;
    }

    private static int getInt(JsonObject object, String key, int fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsInt() : fallback;
    }

    private static boolean getBoolean(JsonObject object, String key, boolean fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsBoolean() : fallback;
    }

    public static final class ModelAsset {
        public final String identifier;
        public final int textureWidth;
        public final int textureHeight;
        public final List<Bone> roots;
        public final List<Bone> bones;
        public final Bounds bounds;
        public final List<String> warnings;

        private ModelAsset(String identifier, int textureWidth, int textureHeight, List<Bone> roots,
                           List<Bone> bones, Bounds bounds, List<String> warnings) {
            this.identifier = identifier;
            this.textureWidth = Math.max(1, textureWidth);
            this.textureHeight = Math.max(1, textureHeight);
            this.roots = roots;
            this.bones = bones;
            this.bounds = bounds;
            this.warnings = warnings;
        }
    }

    public static final class Bone {
        public final String name;
        public final String parentName;
        public final Vec3 pivot;
        public final Vec3 rotation;
        public final boolean neverRender;
        public final List<Cube> cubes = new ArrayList<>();
        public final List<Bone> children = new ArrayList<>();

        private Bone(String name, String parentName, Vec3 pivot, Vec3 rotation, boolean neverRender) {
            this.name = name;
            this.parentName = parentName;
            this.pivot = pivot;
            this.rotation = rotation;
            this.neverRender = neverRender;
        }
    }

    public static final class Cube {
        public final Vec3 origin;
        public final Vec3 size;
        public final Vec3 pivot;
        public final Vec3 rotation;
        public final float inflate;
        public final boolean mirror;
        public final float[] boxUv;
        public final Map<String, FaceUV> faceUvs;

        private Cube(Vec3 origin, Vec3 size, Vec3 pivot, Vec3 rotation, float inflate,
                     boolean mirror, float[] boxUv, Map<String, FaceUV> faceUvs) {
            this.origin = origin;
            this.size = size;
            this.pivot = pivot;
            this.rotation = rotation;
            this.inflate = inflate;
            this.mirror = mirror;
            this.boxUv = boxUv;
            this.faceUvs = faceUvs;
        }
    }

    public static final class FaceUV {
        public final float u;
        public final float v;
        public final float width;
        public final float height;

        private FaceUV(float u, float v, float width, float height) {
            this.u = u;
            this.v = v;
            this.width = width;
            this.height = height;
        }
    }

    public static final class Vec3 {
        public static final Vec3 ZERO = new Vec3(0, 0, 0);
        public static final Vec3 ONE = new Vec3(1, 1, 1);
        public final double x;
        public final double y;
        public final double z;

        public Vec3(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public Vec3 add(Vec3 other) {
            return new Vec3(x + other.x, y + other.y, z + other.z);
        }

        public Vec3 subtract(Vec3 other) {
            return new Vec3(x - other.x, y - other.y, z - other.z);
        }

        public Vec3 multiply(double factor) {
            return new Vec3(x * factor, y * factor, z * factor);
        }
    }

    public static final class Bounds {
        public final double minX;
        public final double minY;
        public final double minZ;
        public final double maxX;
        public final double maxY;
        public final double maxZ;
        private final boolean empty;

        private Bounds(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, boolean empty) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.empty = empty;
        }

        public boolean isEmpty() {
            return empty;
        }

        public double centerX() { return (minX + maxX) * 0.5; }
        public double centerY() { return (minY + maxY) * 0.5; }
        public double centerZ() { return (minZ + maxZ) * 0.5; }
        public double width() { return Math.max(1, maxX - minX); }
        public double height() { return Math.max(1, maxY - minY); }
        public double depth() { return Math.max(1, maxZ - minZ); }

        private static Bounds fromBones(List<Bone> bones) {
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;
            for (Bone bone : bones) {
                for (Cube cube : bone.cubes) {
                    minX = Math.min(minX, cube.origin.x - cube.inflate);
                    minY = Math.min(minY, cube.origin.y - cube.inflate);
                    minZ = Math.min(minZ, cube.origin.z - cube.inflate);
                    maxX = Math.max(maxX, cube.origin.x + cube.size.x + cube.inflate);
                    maxY = Math.max(maxY, cube.origin.y + cube.size.y + cube.inflate);
                    maxZ = Math.max(maxZ, cube.origin.z + cube.size.z + cube.inflate);
                }
            }
            if (!Double.isFinite(minX)) return new Bounds(0, 0, 0, 1, 1, 1, true);
            return new Bounds(minX, minY, minZ, maxX, maxY, maxZ, false);
        }
    }

    public static final class AnimationFile {
        public final List<AnimationClip> clips;
        public final List<String> warnings;

        private AnimationFile(List<AnimationClip> clips, List<String> warnings) {
            this.clips = clips;
            this.warnings = warnings;
        }
    }

    public static final class AnimationClip {
        public final String id;
        public final float duration;
        public final boolean loop;
        public final Map<String, BoneTrack> tracks;
        public final Path source;

        private AnimationClip(String id, float duration, boolean loop, Map<String, BoneTrack> tracks, Path source) {
            this.id = id;
            this.duration = duration;
            this.loop = loop;
            this.tracks = tracks;
            this.source = source;
        }
    }

    public static final class BoneTrack {
        public final Channel rotation;
        public final Channel position;
        public final Channel scale;

        private BoneTrack(Channel rotation, Channel position, Channel scale) {
            this.rotation = rotation;
            this.position = position;
            this.scale = scale;
        }

        public float maxTime() {
            return Math.max(rotation.maxTime(), Math.max(position.maxTime(), scale.maxTime()));
        }
    }

    public static final class Channel {
        public static final Channel EMPTY = new Channel(List.of());
        public final List<Keyframe> keyframes;

        private Channel(List<Keyframe> keyframes) {
            this.keyframes = keyframes;
        }

        public float maxTime() {
            return keyframes.isEmpty() ? 0 : keyframes.get(keyframes.size() - 1).time;
        }

        public Vec3 sample(float time, Vec3 fallback) {
            if (keyframes.isEmpty()) return fallback;
            if (time <= keyframes.get(0).time) return keyframes.get(0).post;
            int last = keyframes.size() - 1;
            if (time >= keyframes.get(last).time) return keyframes.get(last).post;

            for (int index = 0; index < last; index++) {
                Keyframe a = keyframes.get(index);
                Keyframe b = keyframes.get(index + 1);
                if (time < a.time || time >= b.time) continue;
                if (a.interpolation == Interpolation.STEP) return a.post;
                float span = Math.max(0.00001f, b.time - a.time);
                float alpha = (time - a.time) / span;
                if (a.interpolation == Interpolation.CATMULLROM) {
                    Vec3 before = keyframes.get(Math.max(0, index - 1)).post;
                    Vec3 after = keyframes.get(Math.min(last, index + 2)).post;
                    return catmull(before, a.post, b.pre, after, alpha);
                }
                return lerp(a.post, b.pre, alpha);
            }
            return keyframes.get(last).post;
        }

        private static Vec3 lerp(Vec3 a, Vec3 b, float t) {
            return new Vec3(
                    a.x + (b.x - a.x) * t,
                    a.y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * t
            );
        }

        private static Vec3 catmull(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float t) {
            double t2 = t * t;
            double t3 = t2 * t;
            return new Vec3(
                    0.5 * ((2 * p1.x) + (-p0.x + p2.x) * t + (2*p0.x - 5*p1.x + 4*p2.x - p3.x)*t2 + (-p0.x + 3*p1.x - 3*p2.x + p3.x)*t3),
                    0.5 * ((2 * p1.y) + (-p0.y + p2.y) * t + (2*p0.y - 5*p1.y + 4*p2.y - p3.y)*t2 + (-p0.y + 3*p1.y - 3*p2.y + p3.y)*t3),
                    0.5 * ((2 * p1.z) + (-p0.z + p2.z) * t + (2*p0.z - 5*p1.z + 4*p2.z - p3.z)*t2 + (-p0.z + 3*p1.z - 3*p2.z + p3.z)*t3)
            );
        }
    }

    public static final class Keyframe {
        public final float time;
        public final Vec3 pre;
        public final Vec3 post;
        public final Interpolation interpolation;

        private Keyframe(float time, Vec3 pre, Vec3 post, Interpolation interpolation) {
            this.time = time;
            this.pre = pre;
            this.post = post;
            this.interpolation = interpolation;
        }
    }

    public enum Interpolation {
        LINEAR, STEP, CATMULLROM
    }
}
