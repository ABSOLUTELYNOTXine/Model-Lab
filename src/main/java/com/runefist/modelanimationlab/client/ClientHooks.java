package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.runefist.modelanimationlab.ModelAnimationLab;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = ModelAnimationLab.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientHooks {
    private static KeyMapping openLab;

    private ClientHooks() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        openLab = new KeyMapping(
                "key.modelanimationlab.open",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                "key.categories.modelanimationlab"
        );
        event.register(openLab);
    }

    @Mod.EventBusSubscriber(modid = ModelAnimationLab.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {
        }

        @SubscribeEvent
        public static void clientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            ModelLabRuntime.tick();
            Minecraft minecraft = Minecraft.getInstance();
            if (openLab != null && openLab.consumeClick() && minecraft.player != null) {
                minecraft.setScreen(new ModelLabScreen());
            }
        }
    }
}
