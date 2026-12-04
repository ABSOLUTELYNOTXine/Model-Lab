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
    private static final int BG = 0xFF0D1218;
    private static final int PANEL = 0xFF17212B;
    private static final int PANEL_DARK = 0xFF111922;
    private static final int PANEL_RAISED = 0xFF202C37;
    private static final int BORDER = 0xFF425361;
    private static final int BORDER_SOFT = 0xFF2A3945;
    private static final int TEXT = 0xFFF0F1EA;
    private static final int MUTED = 0xFF9AAAB3;
    private static final int ACCENT = 0xFFFFB84D;
    private static final int ACCENT_COOL = 0xFF63D7C7;
    private static final int SELECTED = 0xFF3B3022;

    private List<PackCatalog.PackEntry> packs = new ArrayList<>();
    private PackCatalog.LoadedPack loaded;
    private final List<TextureEntry> textureEntries = new ArrayList<>();
    private TextureHandle fallbackTexture;
    private EditBox search;

    private int packIndex = -1;
    private int modelIndex;
    private int textureIndex;
    private int clipIndex = -1;
    private int animationScroll;
    private int packScroll;
    private int namespaceScroll;
    private int modelScroll;
    private int textureScroll;
    private boolean installedMode;
    private List<InstalledAssetCatalog.NamespaceEntry> installedNamespaces = new ArrayList<>();
    private int installedIndex = -1;
    private String status = "Scanning packs...";
    private boolean focusMode;
    private boolean draggingViewport;
    private boolean draggingTimeline;
    private double lastMouseX;
    private double lastMouseY;
    private float cameraYaw = -28.0f;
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
            leftW = Math.max(164, Math.min(196, (int) (width / 4.7)));
            rightW = Math.max(178, Math.min(214, (int) (width / 4.2)));
            viewX = leftX + leftW + 6;
            rightX = width - rightW - 8;
            viewW = Math.max(120, rightX - viewX - 6);
        }
        panelTop = 42;
        dockTop = height - 78;
        panelBottom = dockTop - 8;
    }

    private void reloadCurrentSource() {
        if (installedMode) {
            String preserve = installedIndex >= 0 && installedIndex < installedNamespaces.size()
                    ? installedNamespaces.get(installedIndex).namespace : null;
            reloadInstalledNamespaces(preserve);
        } else {
            reloadPacks(loaded == null ? null : loaded.entry.name);
        }
    }

    private void switchSource(boolean useInstalled) {
        if (installedMode == useInstalled) return;
        installedMode = useInstalled;
        packScroll = 0;
        namespaceScroll = 0;
        modelScroll = 0;
        textureScroll = 0;
        if (installedMode) reloadInstalledNamespaces(null);
        else reloadPacks(packs.isEmpty() ? null : packs.get(Mth.clamp(packIndex, 0, packs.size() - 1)).name);
    }

    private void reloadInstalledNamespaces(String preserveName) {
        try {
            installedNamespaces = InstalledAssetCatalog.scan();
            int selected = -1;
            if (preserveName != null) {
                for (int i = 0; i < installedNamespaces.size(); i++) {
                    if (installedNamespaces.get(i).namespace.equals(preserveName)) {
                        selected = i;
                        break;
                    }
                }
            }
            if (selected < 0 && !installedNamespaces.isEmpty()) {
                selected = Mth.clamp(installedIndex, 0, installedNamespaces.size() - 1);
            }
            if (selected < 0) {
                if (WorldPreviewRenderer.isActive()) WorldPreviewRenderer.clear();
                clearLoaded();
                installedIndex = -1;
                status = "No previewable resources found in loaded namespaces";
            } else {
                selectInstalledNamespace(selected);
                status = "Scanned " + installedNamespaces.size() + " namespace(s)";
            }
        } catch (Exception exception) {
            status = "Could not scan installed resources: " + exception.getMessage();
            installedNamespaces = new ArrayList<>();
            clearLoaded();
        }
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
        if (WorldPreviewRenderer.isActive()) WorldPreviewRenderer.clear();
        for (TextureEntry texture : textureEntries) {
            if (texture.handle != null) texture.handle.close();
        }
        textureEntries.clear();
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

        for (Path path : loaded.textures) textureEntries.add(TextureEntry.fromFile(path));
        modelScroll = 0;
        textureScroll = 0;
        textureIndex = defaultTextureIndex();
        if (textureEntries.isEmpty()) {
            fallbackTexture = TextureHandle.checkerboard();
            status = name + ": no usable PNG texture found";
        } else {
            status = name + ": " + loaded.models.size() + " model(s), "
                    + loaded.clips.size() + " animation(s), " + textureEntries.size() + " texture(s)";
        }
        selectClip(defaultClipIndex());
    }

    private void selectInstalledNamespace(int index) {
        if (index < 0 || index >= installedNamespaces.size()) return;
        InstalledAssetCatalog.NamespaceEntry namespace = installedNamespaces.get(index);
        if (WorldPreviewRenderer.isActive()) WorldPreviewRenderer.clear();
        clearLoaded();
        installedIndex = index;
        modelIndex = 0;
        textureIndex = 0;
        modelScroll = 0;
        textureScroll = 0;
        animationScroll = 0;
        search.setValue("");
        try {
            InstalledAssetCatalog.LoadedNamespace result = InstalledAssetCatalog.materialize(namespace);
            loaded = result.pack;
            for (Path texture : result.textures) {
                textureEntries.add(TextureEntry.fromFile(texture));
            }
            textureIndex = defaultTextureIndex();
            if (textureEntries.isEmpty()) {
                fallbackTexture = TextureHandle.checkerboard();
                status = namespace.namespace + ": no PNG textures";
            } else {
                status = namespace.namespace + ": " + loaded.models.size() + " model(s), "
                        + loaded.clips.size() + " clip(s), " + textureEntries.size() + " texture(s)";
            }
            selectClip(defaultClipIndex());
        } catch (IOException exception) {
            status = "Could not read " + namespace.namespace + ": " + exception.getMessage();
            loaded = null;
            fallbackTexture = TextureHandle.checkerboard();
        }
    }

    private int defaultClipIndex() {
        if (loaded == null || loaded.clips.isEmpty()) return -1;
        for (int i = 0; i < loaded.clips.size(); i++) {
            String id = loaded.clips.get(i).id;
            int separator = id.lastIndexOf('.');
            String name = separator >= 0 ? id.substring(separator + 1) : id;
            if ("idle".equalsIgnoreCase(name)) return i;
        }
        return 0;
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

    private int defaultTextureIndex() {
        if (textureEntries.isEmpty()) return 0;

        String modelName = "";
        if (loaded != null && !loaded.models.isEmpty()) {
            modelName = loaded.models.get(Mth.clamp(modelIndex, 0, loaded.models.size() - 1))
                    .source.getFileName().toString().toLowerCase(Locale.ROOT);
            if (modelName.endsWith(".geo.json")) {
                modelName = modelName.substring(0, modelName.length() - ".geo.json".length());
            } else if (modelName.endsWith(".json")) {
                modelName = modelName.substring(0, modelName.length() - ".json".length());
            }
        }

        if (!modelName.isBlank()) {
            for (int i = 0; i < textureEntries.size(); i++) {
                String label = textureEntries.get(i).label.toLowerCase(Locale.ROOT);
                if ((label.equals(modelName + ".png") || label.endsWith("/" + modelName + ".png")
                        || label.endsWith("_" + modelName + ".png")) && !isAlternateTexture(label)) {
                    return i;
                }
            }
            for (int i = 0; i < textureEntries.size(); i++) {
                String label = textureEntries.get(i).label.toLowerCase(Locale.ROOT);
                if (label.contains(modelName) && !isAlternateTexture(label)) return i;
            }
        }

        for (int i = 0; i < textureEntries.size(); i++) {
            String label = textureEntries.get(i).label.toLowerCase(Locale.ROOT);
            if (label.contains("normal") || label.contains("default")) return i;
        }
        for (int i = 0; i < textureEntries.size(); i++) {
            if (!isAlternateTexture(textureEntries.get(i).label.toLowerCase(Locale.ROOT))) return i;
        }
        return 0;
    }

    private boolean isAlternateTexture(String label) {
        return label.contains("eepy") || label.contains("sleep")
                || label.contains("enraged") || label.contains("angry")
                || label.contains("baby") || label.contains("juvenile")
                || label.contains("albino") || label.contains("melanistic");
    }

    private TextureHandle selectedTexture() {
        if (!textureEntries.isEmpty()) {
            textureIndex = Mth.clamp(textureIndex, 0, textureEntries.size() - 1);
            TextureEntry entry = textureEntries.get(textureIndex);
            if (entry.handle == null && !entry.failed) {
                try {
                    entry.handle = TextureHandle.load(entry.file);
                } catch (Exception exception) {
                    entry.failed = true;
                    if (loaded != null) loaded.warnings.add(entry.label + ": " + exception.getMessage());
                    status = "Could not load texture " + entry.label;
                }
            }
            if (entry.handle != null) return entry.handle;
        }
        if (fallbackTexture == null) fallbackTexture = TextureHandle.checkerboard();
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
        gui.fill(0, 0, width, 36, PANEL_DARK);
        gui.fill(0, 0, width, 3, ACCENT);
        gui.fill(0, 35, width, 36, BORDER);
        gui.drawString(font, "MOTION", 12, 10, ACCENT, true);
        gui.drawString(font, "LAB", 63, 10, TEXT, true);
        gui.fill(91, 9, 92, 26, BORDER);
        gui.drawString(font, "ASSET WORKBENCH", 101, 12, MUTED, false);

        String source = installedMode ? "INSTALLED ASSETS" : "LOCAL PACKS";
        String packName = loaded == null ? "NO SELECTION" : loaded.entry.name.toUpperCase(Locale.ROOT);
        int infoX = 242;
        gui.fill(infoX, 10, infoX + 3, 25, installedMode ? ACCENT_COOL : ACCENT);
        gui.drawString(font, source, infoX + 10, 8, installedMode ? ACCENT_COOL : ACCENT, true);
        gui.drawString(font, ellipsis(packName, Math.max(80, width - infoX - 160)), infoX + 10, 19, TEXT, false);

        int x = width - 130;
        drawButton(gui, x, 7, 62, 22, "RESCAN", true);
        drawButton(gui, x + 67, 7, 55, 22, focusMode ? "BACK" : "FOCUS", false);
    }

    private void drawAssetsPanel(GuiGraphics gui) {
        gui.fill(leftX, panelTop, leftX + leftW, panelBottom, PANEL);
        gui.fill(leftX, panelTop, leftX + leftW, panelTop + 2, ACCENT_COOL);
        gui.fill(leftX, panelBottom - 1, leftX + leftW, panelBottom, BORDER);
        gui.fill(leftX, panelTop, leftX + 1, panelBottom, BORDER_SOFT);
        gui.fill(leftX + leftW - 1, panelTop, leftX + leftW, panelBottom, BORDER_SOFT);

        int tabY = panelTop + 4;
        int tabWidth = (leftW - 14) / 2;
        drawButton(gui, leftX + 4, tabY, tabWidth, 18, "FOLDERS", !installedMode);
        drawButton(gui, leftX + 8 + tabWidth, tabY, tabWidth, 18, "INSTALLED", installedMode);

        int topHeaderY = panelTop + 28;
        int topRowsY = panelTop + 43;
        drawSection(gui, installedMode ? "RESOURCE NAMESPACES" : "MODEL PACKS", leftX + 8, topHeaderY);
        if (installedMode) {
            for (int i = namespaceScroll; i < Math.min(installedNamespaces.size(), namespaceScroll + 4); i++) {
                InstalledAssetCatalog.NamespaceEntry entry = installedNamespaces.get(i);
                String label = entry.namespace + "  "
                        + entry.models.size() + "/" + entry.animations.size() + "/" + entry.textures.size();
                drawListRow(gui, leftX + 5, topRowsY + (i - namespaceScroll) * 17,
                        leftW - 10, 16, label, i == installedIndex);
            }
        } else {
            for (int i = packScroll; i < Math.min(packs.size(), packScroll + 4); i++) {
                drawListRow(gui, leftX + 5, topRowsY + (i - packScroll) * 17,
                        leftW - 10, 16, packs.get(i).name, i == packIndex);
            }
        }

        int modelHeaderY = panelTop + 118;
        int modelRowsY = panelTop + 133;
        drawSection(gui, "MODELS", leftX + 8, modelHeaderY);
        if (loaded == null || loaded.models.isEmpty()) {
            drawMuted(gui, installedMode ? "No JSON geometry" : "No geometry", leftX + 9, modelRowsY + 3);
        } else {
            for (int i = modelScroll; i < Math.min(loaded.models.size(), modelScroll + 4); i++) {
                String name = loaded.models.get(i).source.getFileName().toString();
                drawListRow(gui, leftX + 5, modelRowsY + (i - modelScroll) * 17,
                        leftW - 10, 16, name, i == modelIndex);
            }
        }

        int textureHeaderY = panelTop + 208;
        int textureRowsY = panelTop + 223;
        drawSection(gui, "TEXTURES", leftX + 8, textureHeaderY);
        if (textureEntries.isEmpty()) {
            drawMuted(gui, "No PNG textures", leftX + 9, textureRowsY + 3);
        } else {
            int visible = Math.max(1, Math.min(8, (panelBottom - textureRowsY - 4) / 17));
            for (int i = textureScroll; i < Math.min(textureEntries.size(), textureScroll + visible); i++) {
                TextureEntry entry = textureEntries.get(i);
                drawListRow(gui, leftX + 5, textureRowsY + (i - textureScroll) * 17,
                        leftW - 10, 16, entry.label, i == textureIndex);
            }
        }
    }

    private void drawViewport(GuiGraphics gui) {
        gui.fill(viewX, panelTop, viewX + viewW, panelBottom, PANEL);
        gui.fill(viewX, panelTop, viewX + viewW, panelTop + 2, ACCENT);
        gui.fill(viewX, panelBottom - 1, viewX + viewW, panelBottom, BORDER);
        gui.drawString(font, "01 / SCENE VIEW", viewX + 10, panelTop + 8, TEXT, true);
        gui.drawString(font, "ORBIT  /  ZOOM", viewX + 10, panelTop + 20, MUTED, false);
        drawButton(gui, viewX + viewW - 87, panelTop + 6, 78, 19, "RESET VIEW", false);

        int sceneTop = panelTop + 34;
        int sceneBottom = panelBottom - 30;
        gui.fill(viewX + 1, sceneTop, viewX + viewW - 1, sceneBottom, 0xFF101820);
        gui.fill(viewX + 1, sceneTop, viewX + viewW - 1, sceneTop + 1, BORDER_SOFT);
        drawGrid(gui, sceneTop, sceneBottom);

        BedrockAssets.ModelAsset model = selectedModel();
        TextureHandle texture = selectedTexture();
        if (model != null && texture != null) {
            RenderSystem.enableDepthTest();
            ModelRenderer.renderInGui(gui, model, texture.location, ModelLabRuntime.PLAYER.samplePose(),
                    viewX + 5, sceneTop + 2, viewW - 10, sceneBottom - sceneTop - 4,
                    cameraYaw, 0.0f, cameraZoom);
            RenderSystem.disableDepthTest();
            gui.fill(viewX + 8, panelBottom - 27, viewX + viewW - 8, panelBottom - 26, BORDER_SOFT);
            gui.drawString(font, shortModelName(model.identifier), viewX + 10, panelBottom - 20, TEXT, true);
            gui.drawString(font, model.bones.size() + " BONES  /  "
                    + model.bones.stream().mapToInt(bone -> bone.cubes.size()).sum() + " CUBOIDS",
                    viewX + viewW - 150, panelBottom - 20, ACCENT_COOL, false);
        } else if (texture != null) {
            drawTexturePreview(gui, texture, viewX + 12, sceneTop + 10, viewW - 24, sceneBottom - sceneTop - 20);
            drawCentered(gui, texture.displayName, viewX + viewW / 2, panelBottom - 21, TEXT);
        } else {
            drawCentered(gui, "No previewable assets", viewX + viewW / 2, sceneTop + (sceneBottom - sceneTop) / 2 - 4, MUTED);
            drawCentered(gui, "Add a pack or scan installed namespaces", viewX + viewW / 2,
                    sceneTop + (sceneBottom - sceneTop) / 2 + 10, MUTED);
        }
    }

    private void drawTexturePreview(GuiGraphics gui, TextureHandle texture,
                                    int x, int y, int availableWidth, int availableHeight) {
        float fit = Math.min(availableWidth / (float) Math.max(1, texture.width),
                availableHeight / (float) Math.max(1, texture.height));
        fit = Math.max(0.01f, fit);
        int drawWidth = Math.max(1, Math.round(texture.width * fit));
        int drawHeight = Math.max(1, Math.round(texture.height * fit));
        int drawX = x + (availableWidth - drawWidth) / 2;
        int drawY = y + (availableHeight - drawHeight) / 2;
        gui.fill(drawX - 2, drawY - 2, drawX + drawWidth + 2, drawY + drawHeight + 2, BORDER);
        gui.blit(texture.location, drawX, drawY, drawWidth, drawHeight,
                0.0f, 0.0f, texture.width, texture.height, texture.width, texture.height);
    }

    private void drawGrid(GuiGraphics gui, int top, int bottom) {
        int cx = viewX + viewW / 2;
        int horizon = top + (bottom - top) * 2 / 3;
        gui.fill(viewX + 8, horizon, viewX + viewW - 8, horizon + 1, 0xFF344654);
        for (int i = -6; i <= 6; i++) {
            int offset = i * Math.max(9, viewW / 24);
            int alpha = i == 0 ? 0x665FD7C7 : 0x263B6570;
            gui.fill(cx + offset, horizon, cx + offset + 1, bottom - 6, alpha);
        }
        for (int i = 0; i <= 6; i++) {
            int yy = horizon + i * Math.max(4, (bottom - horizon - 6) / 6);
            int alpha = i == 0 ? 0x663D8F88 : 0x263B6570;
            gui.fill(viewX + 8, yy, viewX + viewW - 8, yy + 1, alpha);
        }
        gui.fill(cx - 1, horizon - 5, cx + 2, horizon + 5, ACCENT);
        gui.fill(cx - 5, horizon - 1, cx + 5, horizon + 2, ACCENT_COOL);
    }

    private void drawInspector(GuiGraphics gui) {
        gui.fill(rightX, panelTop, rightX + rightW, panelBottom, PANEL);
        gui.fill(rightX, panelTop, rightX + rightW, panelTop + 2, ACCENT_COOL);
        gui.fill(rightX, panelBottom - 1, rightX + rightW, panelBottom, BORDER);
        gui.fill(rightX, panelTop, rightX + 1, panelBottom, BORDER_SOFT);
        gui.fill(rightX + rightW - 1, panelTop, rightX + rightW, panelBottom, BORDER_SOFT);
        gui.drawString(font, "02 / ANIMATION", rightX + 9, panelTop + 8, TEXT, true);
        gui.drawString(font, loaded == null ? "0 CLIPS" : loaded.clips.size() + " CLIPS",
                rightX + rightW - 58, panelTop + 8, ACCENT, false);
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
        gui.fill(8, dockTop, width - 8, dockTop + 2, ACCENT);
        gui.fill(8, height - 9, width - 8, height - 8, BORDER);
        gui.drawString(font, "03 / PLAYBACK", 16, dockTop + 3, MUTED, true);

        int y = dockTop + 12;
        drawButton(gui, 16, y, 50, 20, ModelLabRuntime.PLAYER.isPlaying() ? "Pause" : "Play", true);
        drawButton(gui, 70, y, 44, 20, "Stop", false);
        drawButton(gui, 118, y, 56, 20, ModelLabRuntime.PLAYER.isLoop() ? "Loop: ON" : "Loop: OFF", false);
        drawButton(gui, 178, y, 54, 20, String.format(Locale.ROOT, "%.2fx", ModelLabRuntime.PLAYER.getSpeed()), false);
        drawButton(gui, 236, y, 90, 20, WorldPreviewRenderer.isActive() ? "Remove view" : "Spawn view", false);

        int lineX = 340;
        int lineW = Math.max(40, width - lineX - 24);
        int lineY = y + 9;
        gui.fill(lineX, lineY - 2, lineX + lineW, lineY + 5, BORDER_SOFT);
        gui.fill(lineX, lineY - 2, lineX + lineW, lineY - 1, BORDER);
        float duration = ModelLabRuntime.PLAYER.getDuration();
        float progress = duration <= 0 ? 0 : ModelLabRuntime.PLAYER.getTime() / duration;
        int knobX = lineX + (int) (Mth.clamp(progress, 0, 1) * lineW);
        gui.fill(lineX, lineY, knobX, lineY + 3, ACCENT);
        gui.fill(knobX - 3, lineY - 4, knobX + 4, lineY + 8, ACCENT);
        String time = String.format(Locale.ROOT, "%.2f / %.2f sec", ModelLabRuntime.PLAYER.getTime(), duration);
        gui.drawString(font, time, lineX, y + 25, MUTED, false);
        gui.drawString(font, "SPACE  PLAY/PAUSE    ← →  FRAME    HOME  RESET",
                lineX + 150, y + 25, MUTED, false);
    }

    private void drawStatus(GuiGraphics gui) {
        int color = loaded != null && !loaded.warnings.isEmpty() ? 0xFFE0B46A : MUTED;
        gui.fill(8, height - 22, 10, height - 10, color);
        gui.drawString(font, ellipsis(status, Math.max(80, width / 2 - 24)), 15, height - 17, color, false);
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
        gui.fill(x, y, x + w, y + h, selected ? SELECTED : 0xFF131D26);
        gui.fill(x, y, x + w, y + 1, selected ? ACCENT : BORDER_SOFT);
        gui.fill(x, y + h - 1, x + w, y + h, BORDER_SOFT);
        gui.fill(x, y, x + 1, y + h, selected ? ACCENT : BORDER_SOFT);
        gui.fill(x + w - 1, y, x + w, y + h, BORDER_SOFT);
        if (selected) gui.fill(x + 2, y + 2, x + 4, y + h - 2, ACCENT);
        gui.drawString(font, ellipsis(label, w - 14), x + 7, y + 4,
                selected ? ACCENT : TEXT, selected);
    }

    private void drawButton(GuiGraphics gui, int x, int y, int w, int h, String label, boolean primary) {
        int outline = primary ? ACCENT : BORDER;
        gui.fill(x, y, x + w, y + h, primary ? 0xFF332A1D : 0xFF17232D);
        gui.fill(x, y, x + w, y + 1, outline);
        gui.fill(x, y + h - 1, x + w, y + h, outline);
        gui.fill(x, y, x + 1, y + h, outline);
        gui.fill(x + w - 1, y, x + w, y + h, outline);
        if (primary) gui.fill(x + 2, y + 2, x + 3, y + h - 2, ACCENT);
        drawCentered(gui, label, x + w / 2, y + (h - 8) / 2,
                primary ? ACCENT : TEXT);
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

        if (mouseX >= width - 130 && mouseY >= 7 && mouseY <= 29) {
            if (mouseX < width - 63) reloadCurrentSource();
            else focusMode = !focusMode;
            return true;
        }

        if (mouseX >= viewX + viewW - 88 && mouseX <= viewX + viewW
                && mouseY >= panelTop + 3 && mouseY <= panelTop + 25) {
            cameraYaw = -28;
            cameraZoom = 1.0f;
            return true;
        }

        if (!focusMode && mouseX >= leftX && mouseX <= leftX + leftW
                && mouseY >= panelTop + 4 && mouseY <= panelTop + 23) {
            switchSource(mouseX >= leftX + leftW / 2);
            return true;
        }

        if (mouseX >= viewX && mouseX <= viewX + viewW && mouseY >= panelTop + 34 && mouseY <= panelBottom - 30) {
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

        if (mouseY >= dockTop + 12 && mouseY <= dockTop + 32) {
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
        int topRowsY = panelTop + 43;
        if (mouseY >= topRowsY && mouseY < topRowsY + 4 * 17) {
            int row = (mouseY - topRowsY) / 17;
            if (installedMode) {
                int index = namespaceScroll + row;
                if (index < installedNamespaces.size()) selectInstalledNamespace(index);
            } else {
                int index = packScroll + row;
                if (index < packs.size()) selectPack(index);
            }
            return;
        }

        int modelRowsY = panelTop + 133;
        if (mouseY >= modelRowsY && mouseY < modelRowsY + 4 * 17 && loaded != null) {
            int index = modelScroll + (mouseY - modelRowsY) / 17;
            if (index < loaded.models.size()) {
                modelIndex = index;
                ModelLabRuntime.PLAYER.resetPose();
                if (WorldPreviewRenderer.isActive()) WorldPreviewRenderer.clear();
            }
            return;
        }

        int textureRowsY = panelTop + 223;
        if (mouseY >= textureRowsY && mouseY < panelBottom && !textureEntries.isEmpty()) {
            int index = textureScroll + (mouseY - textureRowsY) / 17;
            if (index < textureEntries.size()) textureIndex = index;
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
            lastMouseX = mouseX;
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
                && mouseY >= panelTop + 34 && mouseY <= panelBottom - 30) {
            cameraZoom = Mth.clamp(cameraZoom * (delta > 0 ? 1.12f : 0.89f), 0.25f, 4.0f);
            return true;
        }
        if (!focusMode && mouseX >= rightX && mouseX <= rightX + rightW) {
            animationScroll = Math.max(0, animationScroll - (int) Math.signum(delta));
            return true;
        }
        if (!focusMode && mouseX >= leftX && mouseX <= leftX + leftW) {
            if (mouseY >= panelTop + 43 && mouseY < panelTop + 111) {
                if (installedMode) {
                    namespaceScroll = Mth.clamp(namespaceScroll - (int) Math.signum(delta),
                            0, Math.max(0, installedNamespaces.size() - 4));
                } else {
                    packScroll = Mth.clamp(packScroll - (int) Math.signum(delta),
                            0, Math.max(0, packs.size() - 4));
                }
                return true;
            }
            if (mouseY >= panelTop + 133 && mouseY < panelTop + 201) {
                int count = loaded == null ? 0 : loaded.models.size();
                modelScroll = Mth.clamp(modelScroll - (int) Math.signum(delta), 0, Math.max(0, count - 4));
                return true;
            }
            if (mouseY >= panelTop + 223) {
                textureScroll = Mth.clamp(textureScroll - (int) Math.signum(delta),
                        0, Math.max(0, textureEntries.size() - 8));
                return true;
            }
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
    private static final class TextureEntry {
        private final Path file;
        private final String label;
        private TextureHandle handle;
        private boolean failed;

        private TextureEntry(Path file, String label) {
            this.file = file;
            this.label = label;
        }

        private static TextureEntry fromFile(Path file) {
            return new TextureEntry(file, file.getFileName().toString());
        }
    }

}
