package com.runefist.modelanimationlab.client;

public final class ModelLabRuntime {
    public static final AnimationPlayer PLAYER = new AnimationPlayer();

    private ModelLabRuntime() {
    }

    public static void tick() {
        PLAYER.tick();
    }
}
