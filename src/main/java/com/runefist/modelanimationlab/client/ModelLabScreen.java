package com.runefist.modelanimationlab.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ModelLabScreen extends Screen {
    private static final int BG = 0xFF171B20;
    private static final int PANEL = 0xFF22282F;
    private static final int PANEL_DARK = 0xFF1B2026;
    private static final int BORDER = 0xFF3B444D;
    private static final int TEXT = 0xFFE5E9E2;
    private static final int MUTED = 0xFFA4ADA7;
    private static final int ACCENT = 0xFF65C9AD;
    private static final int SELECTED = 0xFF30463F;

    private List<PackCatalog.PackEntry> packs = new ArrayList<>();
    private PackCatalog.LoadedPack loaded;
    private final List<TextureHandle> textures = new ArrayList<>();
    private TextureHandle fallbackTexture;
    private EditBox search;

    private int packIndex = -1;
    private int modelIndex;
    private int textureIndex;
    private int clipIndex = -1;
    private int animationScroll;
    private int packScroll;
    private String status = "Scanning packs...";
    private boolean focusMode;
    private boolean draggingViewport;
    private boolean draggingTimeline;
    private double lastMouseX;
    private double lastMouseY;
    private float cameraYaw = -28.0f;
    private float cameraPitch = -10.0f;
    private float cameraZoom = 1.0f;

    private int leftX;
    private int leftW;
    private int viewX;
    private int viewW;
    private int rightX;
    private int rightW;
    private int panelTop;
    private int panelBottom;
    private int dockTop;

    public ModelLabScreen() {
        super(Component.literal("Model Animation Lab"));
    }

    @Override
    protected void init() {
        super.init();
        calculateLayout();
        search = new EditBox(font, rightX + 8, panelTop + 27, rightW - 16, 18, Component.literal("Search animations"));
        search.setMaxLength(80);
        search.setHint(Component.literal("Filter animations..."));
        addRenderableWidget(search);
        reloadPacks(null);
    }

    private void calculateLayout() {
        leftX = 8;
        if (focusMode) {
            leftW = 0;
            rightW = 0;
            viewX = 8;
            rightX = width - 8;
            viewW = Math.max(120, rightX - viewX);
        } else {
            leftW = Math.max(118, Math.min(158, width / 5));
            rightW = Math.max(142, Math.min(190, width / 4));
            viewX = leftX + leftW + 6;
            rightX = width - rightW - 8;
            viewW = Math.max(120, rightX - viewX - 6);
        }
        panelTop = 38;
        dockTop = height - 70;
        panelBottom = dockTop - 6;
    }

    private void reloadPacks(String preserveName) {
        try {
            packs = PackCatalog.scan();
            if (preserveName != null) {
                for (int i = 0; i < packs.size(); i++) {
                    if (packs.get(i).name.equals(preserveName)) {
                        selectPack(i);
                        status = "Reloaded " + preserveName;
                        return;
                    }
                }
            }
            if (packs.isEmpty()) {
                clearLoaded();
                packIndex = -1;
                status = "No packs found. Add a folder under " + PackCatalog.ROOT;
                return;
            }
            selectPack(Mth.clamp(packIndex, 0, packs.size() - 1));
            status = "Found " + packs.size() + " pack(s)";
        } catch (IOException exception) {
            status = "Could not scan packs: " + exception.getMessage();
            packs = new ArrayList<>();
            clearLoaded();
        }
    }

    private void clearLoaded() {
        for (TextureHandle texture : textures) {
            if (texture != null) texture.close();
        }
        textures.clear();
        if (fallbackTexture != null) {
            fallbackTexture.close();
            fallbackTexture = null;
        }
        loaded = null;
        clipIndex = -1;
        ModelLabRuntime.PLAYER.select(null);
    }

    private void selectPack(int index) {
        if (index < 0 || index >= packs.size()) return;
        String name = packs.get(index).name;
        if (WorldPreviewRenderer.isActive()) WorldPreviewRenderer.clear();
        clearLoaded();
        packIndex = index;
        loaded = PackCatalog.load(packs.get(index));
        modelIndex = 0;
        textureIndex = 0;
        animationScroll = 0;
        search.setValue("");

        for (Path path : loaded.textures) {
            try {
                textures.add(TextureHandle.load(path));
            } catch (Exception exception) {
                loaded.warnings.add(path.getFileName() + ": " + exception.getMessage());
            }
        }
        if (textures.isEmpty()) {
            fallbackTexture = TextureHandle.checkerboard();
            status = name + ": no usable PNG texture found";
        } else {
            status = name + ": loaded " + loaded.models.size() + " model(s), "
                    + loaded.clips.size() + " animation(s)";
        }

        selectClip(loaded.clips.isEmpty() ? -1 : 0);
    }

    private void selectClip(int index) {
        clipIndex = index;
        if (loaded == null || index < 0 || index >= loaded.clips.size()) {
            ModelLabRuntime.PLAYER.select(null);
            return;
        }
        ModelLabRuntime.PLAYER.select(loaded.clips.get(index));
    }

    private BedrockAssets.ModelAsset selectedModel() {
        if (loaded == null || loaded.models.isEmpty()) return null;
        modelIndex = Mth.clamp(modelIndex, 0, loaded.models.size() - 1);
        return loaded.models.get(modelIndex).model;
    }

    private TextureHandle selectedTexture() {
        if (!textures.isEmpty()) {
            textureIndex = Mth.clamp(textureIndex, 0, textures.size() - 1);
            return textures.get(textureIndex);
        }
        return fallbackTexture;
    }

    private List<BedrockAssets.AnimationClip> filteredClips() {
        if (loaded == null) return List.of();
        String query = search == null ? "" : search.getValue().toLowerCase(Locale.ROOT);
        if (query.isBlank()) return loaded.clips;
        return loaded.clips.stream()
                .filter(clip -> clip.id.toLowerCase(Locale.ROOT).contains(query)
                        || clip.source.getFileName().toString().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        calculateLayout();
        if (search != null) {
            search.setX(rightX + 8);
            search.setY(panelTop + 27);
            search.setWidth(Math.max(0, rightW - 16));
            search.visible = !focusMode;
            search.active = !focusMode;
        }
        gui.fill(0, 0, width, height, BG);
        drawTopBar(gui);
        if (!focusMode) drawAssetsPanel(gui);
        drawViewport(gui);
        if (!focusMode) drawInspector(gui);
        drawPlaybackDock(gui);
        super.render(gui, mouseX, mouseY, partialTick);
        drawStatus(gui);
    }

    private void drawTopBar(GuiGraphics gui) {
        gui.fill(0, 0, width, 30, PANEL_DARK);
        gui.fill(0, 29, width, 30, BORDER);
        gui.drawString(font, "MODEL", 10, 8, ACCENT, false);
        gui.drawString(font, "LAB", 50, 8, TEXT, false);
        String packName = loaded == null ? "No pack selected" : loaded.entry.name;
        gui.drawString(font, packName, 104, 8, MUTED, false);
        int x = width - 118;
        drawButton(gui, x, 5, 52, 20, "Reload", true);
        drawButton(gui, x + 56, 5, 54, 20, focusMode ? "Exit focus" : "Focus", false);
    }

    private void drawAssetsPanel(GuiGraphics gui) {
        gui.fill(leftX, panelTop, leftX + leftW, panelBottom, PANEL);
        gui.fill(leftX, panelTop, leftX + leftW, panelTop + 1, BORDER);
        int y = panelTop + 9;
        drawSection(gui, "PACKS", leftX + 8, y);
        y += 15;
        int visiblePacks = Math.max(1, Math.min(5, (panelBottom - y) / 17));
        for (int i = packScroll; i < Math.min(packs.size(), packScroll + visiblePacks); i++) {
            drawListRow(gui, leftX + 5, y, leftW - 10, 16, packs.get(i).name, i == packIndex);
            y += 17;
        }

        y += 6;
        drawSection(gui, "MODELS", leftX + 8, y);
        y += 15;
        if (loaded == null || loaded.models.isEmpty()) {
            drawMuted(gui, "No geometry", leftX + 9, y);
            y += 17;
        } else {
            for (int i = 0; i < loaded.models.size() && y < panelBottom - 88; i++) {
                String name = loaded.models.get(i).source.getFileName().toString();
                drawListRow(gui, leftX + 5, y, leftW - 10, 16, name, i == modelIndex);
                y += 17;
            }
        }

        y += 6;
        drawSection(gui, "TEXTURES", leftX + 8, y);
        y += 15;
        if (textures.isEmpty()) {
            drawMuted(gui, "Fallback checker", leftX + 9, y);
        } else {
            for (int i = 0; i < textures.size() && y < panelBottom - 12; i++) {
                String name = textures.get(i).source.getFileName().toString();
                drawListRow(gui, leftX + 5, y, leftW - 10, 16, name, i == textureIndex);
                y += 17;
            }
        }
    }

    private void drawViewport(GuiGraphics gui) {
        gui.fill(viewX, panelTop, viewX + viewW, panelBottom, 0xFF242B31);
        gui.fill(viewX, panelTop, viewX + viewW, panelTop + 1, BORDER);
        gui.drawString(font, "3D VIEWPORT", viewX + 8, panelTop + 8, MUTED, false);
        drawButton(gui, viewX + viewW - 85, panelTop + 4, 78, 18, "Reset camera", false);

        int sceneTop = panelTop + 28;
        int sceneBottom = panelBottom - 30;
        gui.fill(viewX + 1, sceneTop, viewX + viewW - 1, sceneBottom, 0xFF20272D);
        drawGrid(gui, sceneTop, sceneBottom);

        BedrockAssets.ModelAsset model = selectedModel();
        TextureHandle texture = selectedTexture();
        if (model != null && texture != null) {
            RenderSystem.enableDepthTest();
            ModelRenderer.renderInGui(gui, model, texture.location, ModelLabRuntime.PLAYER.samplePose(),
                    viewX + 5, sceneTop + 2, viewW - 10, sceneBottom - sceneTop - 4,
                    cameraYaw, cameraPitch, cameraZoom);
            RenderSystem.disableDepthTest();
            gui.drawString(font, shortModelName(model.identifier), viewX + 8, panelBottom - 21, TEXT, false);
        } else {
            drawCentered(gui, "No supported model loaded", viewX + viewW / 2, sceneTop + (sceneBottom - sceneTop) / 2 - 4, MUTED);
            drawCentered(gui, "Place a .geo.json file in the pack's model folder", viewX + viewW / 2,
                    sceneTop + (sceneBottom - sceneTop) / 2 + 10, MUTED);
        }
    }

    private void drawGrid(GuiGraphics gui, int top, int bottom) {
        int cx = viewX + viewW / 2;
        int cy = top + (bottom - top) * 3 / 4;
        for (int i = -3; i <= 3; i++) {
            int offset = i * Math.max(8, viewW / 18);
            gui.fill(cx + offset, cy - 28, cx + offset + 1, bottom, 0x263E5550);
        }
        for (int i = 0; i < 4; i++) {
            int yy = cy + i * Math.max(5, (bottom - cy) / 5);
            gui.fill(viewX + 8, yy, viewX + viewW - 8, yy + 1, 0x263E5550);
        }
    }

    private void drawInspector(GuiGraphics gui) {
        gui.fill(rightX, panelTop, rightX + rightW, panelBottom, PANEL);
        gui.fill(rightX, panelTop, rightX + rightW, panelTop + 1, BORDER);
        gui.drawString(font, "ANIMATIONS", rightX + 8, panelTop + 8, ACCENT, false);
        List<BedrockAssets.AnimationClip> clips = filteredClips();
        int y = panelTop + 50;
        int maxRows = Math.max(1, (panelBottom - y - 42) / 17);
        for (int i = animationScroll; i < Math.min(clips.size(), animationScroll + maxRows); i++) {
            BedrockAssets.AnimationClip clip = clips.get(i);
            int originalIndex = loaded.clips.indexOf(clip);
            boolean active = originalIndex == clipIndex;
            drawListRow(gui, rightX + 5, y, rightW - 10, 16, shortClipName(clip.id), active);
            if (ModelLabRuntime.PLAYER.isPlaying() && active) {
                gui.drawString(font, "▶", rightX + rightW - 18, y + 3, ACCENT, false);
            }
            y += 17;
        }
        int detailsY = panelBottom - 33;
        if (clipIndex >= 0 && loaded != null && clipIndex < loaded.clips.size()) {
            BedrockAssets.AnimationClip clip = loaded.clips.get(clipIndex);
            gui.drawString(font, String.format(Locale.ROOT, "%.2fs", clip.duration), rightX + 8, detailsY, MUTED, false);
            gui.drawString(font, clip.source.getFileName().toString(), rightX + 8, detailsY + 12, MUTED, false);
        } else {
            gui.drawString(font, "No animation selected", rightX + 8, detailsY, MUTED, false);
        }
    }

    private void drawPlaybackDock(GuiGraphics gui) {
        gui.fill(8, dockTop, width - 8, height - 8, PANEL_DARK);
        gui.fill(8, dockTop, width - 8, dockTop + 1, BORDER);

        int y = dockTop + 7;
        drawButton(gui, 16, y, 50, 20, ModelLabRuntime.PLAYER.isPlaying() ? "Pause" : "Play", true);
        drawButton(gui, 70, y, 44, 20, "Stop", false);
        drawButton(gui, 118, y, 56, 20, ModelLabRuntime.PLAYER.isLoop() ? "Loop: ON" : "Loop: OFF", false);
        drawButton(gui, 178, y, 54, 20, String.format(Locale.ROOT, "%.2fx", ModelLabRuntime.PLAYER.getSpeed()), false);
        drawButton(gui, 236, y, 90, 20, WorldPreviewRenderer.isActive() ? "Remove view" : "Spawn view", false);

        int lineX = 340;
        int lineW = Math.max(40, width - lineX - 24);
        int lineY = y + 9;
        gui.fill(lineX, lineY, lineX + lineW, lineY + 3, BORDER);
        float duration = ModelLabRuntime.PLAYER.getDuration();
        float progress = duration <= 0 ? 0 : ModelLabRuntime.PLAYER.getTime() / duration;
        int knobX = lineX + (int) (Mth.clamp(progress, 0, 1) * lineW);
        gui.fill(lineX, lineY, knobX, lineY + 3, ACCENT);
        gui.fill(knobX - 2, lineY - 3, knobX + 3, lineY + 7, TEXT);
        String time = String.format(Locale.ROOT, "%.2f / %.2f sec", ModelLabRuntime.PLAYER.getTime(), duration);
        gui.drawString(font, time, lineX, y + 25, MUTED, false);
        gui.drawString(font, "Space: play/pause   ← →: frame step   Home: reset", lineX + 150, y + 25, MUTED, false);
    }

    private void drawStatus(GuiGraphics gui) {
        int color = loaded != null && !loaded.warnings.isEmpty() ? 0xFFE0B46A : MUTED;
        gui.drawString(font, ellipsis(status, Math.max(80, width / 2 - 24)), 10, height - 17, color, false);
        if (loaded != null && !loaded.warnings.isEmpty()) {
            String warning = loaded.warnings.size() + " warning(s)";
            gui.drawString(font, warning, width - font.width(warning) - 10, height - 17, 0xFFE0B46A, false);
        }
    }

    private String shortClipName(String id) {
        int separator = id.lastIndexOf('.');
        return separator >= 0 && separator < id.length() - 1 ? id.substring(separator + 1) : id;
    }

    private String shortModelName(String id) {
        int separator = id.lastIndexOf('.');
        return separator >= 0 && separator < id.length() - 1 ? id.substring(separator + 1) : id;
    }

    private void drawSection(GuiGraphics gui, String label, int x, int y) {
        gui.drawString(font, label, x, y, MUTED, false);
    }

    private void drawMuted(GuiGraphics gui, String label, int x, int y) {
        gui.drawString(font, label, x, y, 0xFF7D8983, false);
    }

    private void drawListRow(GuiGraphics gui, int x, int y, int w, int h, String label, boolean selected) {
        if (selected) gui.fill(x, y, x + w, y + h, SELECTED);
        gui.drawString(font, ellipsis(label, w - 10), x + 5, y + 4, selected ? ACCENT : TEXT, false);
    }

    private void drawButton(GuiGraphics gui, int x, int y, int w, int h, String label, boolean primary) {
        gui.fill(x, y, x + w, y + h, primary ? SELECTED : 0xFF303840);
        gui.fill(x, y, x + w, y + 1, primary ? ACCENT : BORDER);
        gui.fill(x, y + h - 1, x + w, y + h, 0xFF111519);
        drawCentered(gui, label, x + w / 2, y + (h - 8) / 2, primary ? TEXT : MUTED);
    }

    private void drawCentered(GuiGraphics gui, String label, int centerX, int y, int color) {
        gui.drawString(font, label, centerX - font.width(label) / 2, y, color, false);
    }

    private String ellipsis(String value, int maxWidth) {
        if (font.width(value) <= maxWidth) return value;
        String text = value;
        while (!text.isEmpty() && font.width(text + "...") > maxWidth) {
            text = text.substring(0, text.length() - 1);
        }
        return text + "...";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != 0) return false;
        calculateLayout();

        if (mouseX >= width - 118 && mouseY >= 5 && mouseY <= 25) {
            if (mouseX < width - 62) reloadPacks(loaded == null ? null : loaded.entry.name);
            else {
                focusMode = !focusMode;
            }
            return true;
        }

        if (mouseX >= viewX + viewW - 88 && mouseX <= viewX + viewW
                && mouseY >= panelTop + 3 && mouseY <= panelTop + 25) {
            cameraYaw = -28;
            cameraPitch = -10;
            cameraZoom = 1.0f;
            return true;
        }

        if (mouseX >= viewX && mouseX <= viewX + viewW && mouseY >= panelTop + 28 && mouseY <= panelBottom - 30) {
            draggingViewport = true;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            return true;
        }

        if (!focusMode && mouseX >= leftX && mouseX <= leftX + leftW && mouseY >= panelTop + 24 && mouseY <= panelBottom) {
            handleLeftClick((int) mouseX, (int) mouseY);
            return true;
        }

        if (!focusMode && mouseX >= rightX && mouseX <= rightX + rightW && mouseY >= panelTop + 50 && mouseY <= panelBottom - 40) {
            handleAnimationClick((int) mouseY);
            return true;
        }

        if (mouseY >= dockTop + 7 && mouseY <= dockTop + 29) {
            if (mouseX >= 340) {
                seekFromMouse(mouseX);
                draggingTimeline = true;
            } else {
                handleDockClick((int) mouseX);
            }
            return true;
        }

        if (mouseY > dockTop + 29 && mouseY <= height - 8 && mouseX >= 340) {
            seekFromMouse(mouseX);
            draggingTimeline = true;
            return true;
        }
        return false;
    }

    private void handleLeftClick(int mouseX, int mouseY) {
        int y = panelTop + 24;
        int packRows = Math.max(1, Math.min(5, (panelBottom - y) / 17));
        for (int i = packScroll; i < Math.min(packs.size(), packScroll + packRows); i++) {
            if (mouseY >= y && mouseY < y + 16) {
                selectPack(i);
                return;
            }
            y += 17;
        }
        y += 6 + 15;
        if (loaded != null) {
            for (int i = 0; i < loaded.models.size() && y < panelBottom - 88; i++) {
                if (mouseY >= y && mouseY < y + 16) {
                    modelIndex = i;
                    ModelLabRuntime.PLAYER.resetPose();
                    return;
                }
                y += 17;
            }
            y += 6 + 15;
            for (int i = 0; i < textures.size() && y < panelBottom; i++) {
                if (mouseY >= y && mouseY < y + 16) {
                    textureIndex = i;
                    return;
                }
                y += 17;
            }
        }
    }

    private void handleAnimationClick(int mouseY) {
        List<BedrockAssets.AnimationClip> clips = filteredClips();
        int y = panelTop + 50;
        int maxRows = Math.max(1, (panelBottom - y - 42) / 17);
        for (int i = animationScroll; i < Math.min(clips.size(), animationScroll + maxRows); i++) {
            if (mouseY >= y && mouseY < y + 16) {
                selectClip(loaded.clips.indexOf(clips.get(i)));
                return;
            }
            y += 17;
        }
    }

    private void handleDockClick(int mouseX) {
        if (mouseX >= 16 && mouseX <= 66) {
            ModelLabRuntime.PLAYER.playPause();
        } else if (mouseX >= 70 && mouseX <= 114) {
            ModelLabRuntime.PLAYER.stop();
        } else if (mouseX >= 118 && mouseX <= 174) {
            ModelLabRuntime.PLAYER.setLoop(!ModelLabRuntime.PLAYER.isLoop());
        } else if (mouseX >= 178 && mouseX <= 232) {
            ModelLabRuntime.PLAYER.cycleSpeed();
        } else if (mouseX >= 236 && mouseX <= 326) {
            if (WorldPreviewRenderer.isActive()) {
                WorldPreviewRenderer.clear();
                status = "World preview removed";
            } else if (selectedModel() != null && selectedTexture() != null) {
                WorldPreviewRenderer.spawn(selectedModel(), selectedTexture(), ModelLabRuntime.PLAYER);
                status = "World preview spawned locally";
                minecraft.setScreen(null);
            } else {
                status = "Load a model and texture before spawning the preview";
            }
        }
    }

    private void seekFromMouse(double mouseX) {
        float duration = ModelLabRuntime.PLAYER.getDuration();
        if (duration <= 0) return;
        int lineX = 340;
        int lineW = Math.max(40, width - lineX - 24);
        float progress = Mth.clamp((float) ((mouseX - lineX) / lineW), 0.0f, 1.0f);
        ModelLabRuntime.PLAYER.seek(progress * duration);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingViewport) {
            cameraYaw += (float) (mouseX - lastMouseX) * 0.8f;
            cameraPitch = Mth.clamp(cameraPitch + (float) (mouseY - lastMouseY) * 0.6f, -85.0f, 85.0f);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            return true;
        }
        if (draggingTimeline) {
            seekFromMouse(mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingViewport = false;
        draggingTimeline = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseX >= viewX && mouseX <= viewX + viewW
                && mouseY >= panelTop + 28 && mouseY <= panelBottom - 30) {
            cameraZoom = Mth.clamp(cameraZoom * (delta > 0 ? 1.12f : 0.89f), 0.25f, 4.0f);
            return true;
        }
        if (!focusMode && mouseX >= rightX && mouseX <= rightX + rightW) {
            animationScroll = Math.max(0, animationScroll - (int) Math.signum(delta));
            return true;
        }
        if (!focusMode && mouseX >= leftX && mouseX <= leftX + leftW && mouseY < panelTop + 110) {
            packScroll = Math.max(0, packScroll - (int) Math.signum(delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (search != null && search.isFocused()) return super.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == 32) {
            ModelLabRuntime.PLAYER.playPause();
            return true;
        }
        if (keyCode == 263 || keyCode == 262) {
            float duration = ModelLabRuntime.PLAYER.getDuration();
            if (duration > 0) {
                float step = 1.0f / 20.0f;
                ModelLabRuntime.PLAYER.seek(ModelLabRuntime.PLAYER.getTime() + (keyCode == 263 ? -step : step));
            }
            return true;
        }
        if (keyCode == 268) {
            ModelLabRuntime.PLAYER.resetPose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
