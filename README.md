# Model Animation Lab

A standalone Minecraft Forge 1.20.1 tool for previewing Blockbench Bedrock models, textures and animations in-game.

The first release focuses on a simple workflow:

1. Drop a pack folder into `.minecraft/config/model_animation_lab/packs/<PackName>/`.
2. Put Bedrock geometry JSON in `model/`, PNG textures in `texture/` and Bedrock animation JSON in `animations/`.
3. Open the Model Lab screen, select a model/texture/clip and preview it.
4. Reload files without restarting Minecraft.

Target: Minecraft 1.20.1 · Forge 47.4.28 · Java 17.

This is a client-side development tool. It does not add gameplay mobs or execute imported Java code.
