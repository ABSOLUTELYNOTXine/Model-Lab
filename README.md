# Model Animation Lab

A standalone, client-side Minecraft Forge 1.20.1 mod for previewing Blockbench Bedrock geometry, PNG textures and animation clips.

**Target:** Minecraft 1.20.1 · Forge 47.4.28 · Java 17

## Current first build

- Automatic pack discovery from folders.
- Installed-asset browser: scans actual loaded mod JAR/directory containers and overlays active Resource Manager resources, including resource packs.
- Direct PNG preview from installed resource namespaces, even when a mod has no importable JSON model.
- High-contrast workbench UI with amber/teal status accents, outlined controls and horizontal-only orbit.
- Multiple geometry JSON files, PNG textures and animation JSON files per pack.
- Bedrock bone hierarchy, cube geometry, pivots, base rotations, inflate and UV layouts (box UV and per-face UV).
- Bedrock animation clips with rotation, position and scale channels.
- Linear, step and Catmull-Rom key interpolation.
- Playback, pause, stop, loop, speed, timeline scrubbing and frame stepping.
- Horizontal-only orbit, zoom and focus mode.
- Local world preview placed on the block surface and moved far enough ahead for large models; no real entity, AI, hitbox, or world persistence.
- Thin borders around list rows and buttons; default animation selects IDLE when available.
- Per-file warnings for malformed or unsupported data.
- Reload without restarting the game.

## Install

1. Install Minecraft 1.20.1 with Forge 47.4.28 or a compatible 47.x build.
2. Put the built `model-animation-lab-1.20.1-0.1.0.jar` into the instance's `mods` folder.
3. Start the client.
4. Press **O** to open Model Animation Lab. You can change the key in Controls.

## Add a model pack

The mod creates this folder on first launch:

```text
.minecraft/
└── config/
    └── model_animation_lab/
        └── packs/
            └── MyCreature/
                ├── model/
                │   └── creature.geo.json
                ├── texture/
                │   └── creature.png
                └── animations/
                    ├── movement.animation.json
                    └── idle.animation.json
```

The folder name becomes the pack name. No manifest or Java registration is needed. Filenames do not have to match. All supported clips from every JSON file in `animations/` are combined into one list.

## Tyrannosaurus AP example pack

A converted AP Tyrannosaurus pack is included at `examples/Tyrannosaurus_AP/`:
- 34 bones and 79 cuboids converted from the pinned Java model.
- All 24 original animation definitions, converted to Bedrock animation JSON.
- 4,096 keyframes across 478 animation channels.
- Normal, enraged and sleeping 512×512 body textures.

The source is pinned to UP3's AP snapshot commit `34c67daacb9e93ccbd1aaceec12a53b13e608fda`. The donor provides Java model/animation classes rather than Bedrock `.geo.json` assets, so the example is a documented format conversion. Eye overlay textures are not included because the current preview draws one texture layer at a time.

Copy the `Tyrannosaurus_AP` directory into `config/model_animation_lab/packs/`. The GitHub test release also contains `Tyrannosaurus_AP.zip`.

## Test pack

A small example pack with a three-bone test model, PNG atlas and two separate animation JSON files is included in `examples/TestCreature/`. Copy that folder into `config/model_animation_lab/packs/` to verify the loader before adding your own assets.

## Installed assets

Open the **INSTALLED** tab in the left panel to scan the actual loaded mod JARs/directories and the active Resource Manager. It indexes Bedrock `.geo.json` geometry, `.animation.json` clips and PNG files from the mod's `assets/<namespace>/` resources. Select a namespace to see its JSON models, animations and texture list; a selected PNG is previewed in the center even when no importable geometry exists.

This works without the mod author creating a special Model Lab pack. Java-only model classes cannot be executed or automatically converted, but their installed PNG textures remain available for inspection. Resource packs are included through the Resource Manager overlay.

## Controls

- **O:** open the lab.
- **Left mouse drag in viewport:** orbit the model.
- **Mouse wheel in viewport:** zoom.
- **Reset camera:** restore default angle and zoom.
- **Search animations:** filter by clip name or source filename.
- **Play/Pause, Stop, Loop and Speed:** control the selected clip.
- **Timeline click/drag:** seek through the selected clip.
- **Space:** play/pause.
- **Left/Right:** step by one 20 FPS preview frame.
- **Home:** reset animation pose/time.
- **Spawn view:** render the selected model locally in the world in front of the player.
- **Remove view:** remove the local preview.

## Supported input

This first version targets Blockbench Bedrock format:

- Geometry: `*.geo.json` with `minecraft:geometry`.
- Animations: `*.animation.json` with `animations`.
- Textures: PNG.

Numeric rotation, position and scale channels are supported. Unsupported Molang expressions, poly meshes, unknown bones and invalid files are reported as warnings instead of silently treated as valid data. Java model classes are not executable imports.

## Build

The repository's GitHub Actions workflow builds on a GitHub-hosted Windows 2022 runner with Java 17 and Gradle 8.8.

Locally, with Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The output JAR is in `build/libs/`.

## Important

World Preview is a client-side render-only visual. It does not create or save a Minecraft entity. This mod does not load or execute arbitrary Java, scripts or JAR files from imported packs.
