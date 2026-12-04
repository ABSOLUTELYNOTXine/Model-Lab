package com.runefist.modelanimationlab.client;

import java.util.LinkedHashMap;
import java.util.Map;

public final class AnimationPlayer {
    private BedrockAssets.AnimationClip clip;
    private float time;
    private float speed = 1.0f;
    private boolean playing;
    private boolean loop;

    public void select(BedrockAssets.AnimationClip clip) {
        this.clip = clip;
        this.time = 0.0f;
        this.playing = false;
        this.loop = clip != null && clip.loop;
    }

    public void playPause() {
        if (clip == null || clip.duration <= 0.0f) {
            playing = false;
            return;
        }
        if (!playing && time >= clip.duration && !loop) time = 0.0f;
        playing = !playing;
    }

    public void stop() {
        playing = false;
        time = 0.0f;
    }

    public void resetPose() {
        playing = false;
        time = 0.0f;
    }

    public void tick() {
        if (!playing || clip == null || clip.duration <= 0) return;
        time += speed / 20.0f;
        if (time > clip.duration) {
            if (loop) {
                time %= clip.duration;
            } else {
                time = clip.duration;
                playing = false;
            }
        }
    }

    public void seek(float seconds) {
        if (clip == null) {
            time = 0.0f;
            return;
        }
        time = Math.max(0.0f, Math.min(clip.duration, seconds));
    }

    public void setLoop(boolean loop) {
        this.loop = loop;
    }

    public void cycleSpeed() {
        if (speed < 0.75f) speed = 1.0f;
        else if (speed < 1.25f) speed = 1.5f;
        else if (speed < 1.75f) speed = 2.0f;
        else speed = 0.5f;
    }

    public void setSpeed(float speed) {
        this.speed = Math.max(0.1f, Math.min(4.0f, speed));
    }

    public float getSpeed() { return speed; }
    public float getTime() { return time; }
    public float getDuration() { return clip == null ? 0.0f : clip.duration; }
    public boolean isPlaying() { return playing; }
    public boolean isLoop() { return loop; }
    public BedrockAssets.AnimationClip getClip() { return clip; }

    public Map<String, Transform> samplePose() {
        Map<String, Transform> result = new LinkedHashMap<>();
        if (clip == null) return result;
        for (Map.Entry<String, BedrockAssets.BoneTrack> entry : clip.tracks.entrySet()) {
            BedrockAssets.BoneTrack track = entry.getValue();
            result.put(entry.getKey(), new Transform(
                    track.position.sample(time, BedrockAssets.Vec3.ZERO),
                    track.rotation.sample(time, BedrockAssets.Vec3.ZERO),
                    track.scale.sample(time, BedrockAssets.Vec3.ONE)
            ));
        }
        return result;
    }

    public static final class Transform {
        public final BedrockAssets.Vec3 position;
        public final BedrockAssets.Vec3 rotation;
        public final BedrockAssets.Vec3 scale;

        public Transform(BedrockAssets.Vec3 position, BedrockAssets.Vec3 rotation, BedrockAssets.Vec3 scale) {
            this.position = position;
            this.rotation = rotation;
            this.scale = scale;
        }
    }
}
