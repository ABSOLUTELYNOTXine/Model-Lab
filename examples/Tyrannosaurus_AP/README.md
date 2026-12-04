# Tyrannosaurus AP test pack

Converted from the AP source pinned in UP3.

- Source repository: https://github.com/ABSOLUTELYNOTXine/UNUSUAL-PREHOSTORY
- Source commit: `34c67daacb9e93ccbd1aaceec12a53b13e608fda`
- Original geometry: `TyrannosaurusModel.java`
- Original animation classes:
  - `TyrannosaurusAnimations.java`
  - `TyrannosaurusAttackAnimations.java`
  - `TyrannosaurusIdleAnimations.java`

Converted content:
- 34 bones
- 79 cuboids with original texture offsets, corrected Java face-to-atlas UV mapping, pivots, deformation and mirror flags
- 24 animation clips with 478 channels and 4096 keyframes
- normal, enraged and sleeping body atlases (512×512)

The donor did not contain a Tyrannosaurus Bedrock `.geo.json` or `.animation.json`; the source was Java-defined. These JSON files are a format conversion for the Model Lab Bedrock loader. Original clip identifiers, lengths, loop flags, target bones, keyframe timestamps, vectors and Linear/Catmull-Rom interpolation were retained. The loader also keeps intentionally zero-thickness cuboids used for thin teeth/skin planes, and displays zero-duration static clips such as BABY_TRANSFORM as a one-second preview. Model coordinates are converted from Java's Y-down basis to the Bedrock viewer's Y-up basis.

The separate eye overlay atlases are not included because the current Model Lab preview uses a single selected texture layer.

## Install

Copy this complete folder into `config/model_animation_lab/packs/`. Open Model Lab with **O**, select `Tyrannosaurus_AP`, choose a body texture and then one of the 24 animations.
