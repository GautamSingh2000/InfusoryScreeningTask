# 3D Model Viewer

An Android app that shows several 3D models on the screen at the same time.
Each model sits in its own box. You can move the box, resize it, rotate the model, zoom in,
and show the names of the model's parts.

- **APK:** [app-release.apk](https://github.com/GautamSingh2000/InfusoryScreeningTask/releases/latest/download/app-release.apk)
  (signed, 24 MB, from the [v1.0 release](https://github.com/GautamSingh2000/InfusoryScreeningTask/releases/latest))
- **Video walkthrough:** [https://drive.google.com/file/d/1LQPu_T4YHWA-b4by8jey5R9766pVqPwe/view?usp=sharing]
- **Code:** [github.com/GautamSingh2000/InfusoryScreeningTask](https://github.com/GautamSingh2000/InfusoryScreeningTask)

Built with Kotlin and Jetpack Compose. Works on Android 7.0 (API 24) and newer.

---

## How to use it

1. Tap **Add model** and pick a model. Add as many as you like.
2. **Drag** a box with one finger to move it. **Pinch** with two fingers to make it bigger or smaller.
3. Each box has three buttons:
   - **Rotate button:** turns on interaction mode (the box gets a blue outline). Now one finger
     **rotates** the model and a pinch **zooms** it. The box itself stays still. Tap again to go back.
   - **Label button:** shows or hides the names of the model's parts.
   - **X button:** closes the model and frees its memory.
4. Touching a box brings it to the front.

The two modes never mix. When your first finger touches a box, that box and its mode are locked
until you lift all fingers. A second finger landing on another box can't move or close it.

---

## Which 3D library and why

I used **Filament** (Google's 3D engine) with its **gltfio** add-on for loading `.glb` files.

- It's small and fast, made for phones, and runs on old GPUs (OpenGL ES 3.0).
- It gives me full control over what costs speed and memory, which matters most for this task.
- It tells me where each part of a model is in 3D, which I need for the labels.

I didn't use SceneView. It's easier to start with, but it would create a separate drawing surface
for every model, and that's the slowest setup on a cheap phone.

---

## How it works (in short)

- **One drawing surface for all models.** Every model is drawn into the same full-screen surface,
  each in its own rectangle. Moving or resizing a box just changes that rectangle. Nothing is
  re-created.
- **The boxes are see-through layers** on top of the 3D. They only hold the outline and the three
  buttons.
- **Labels** come from the `.glb` file itself (`extras.prop` on each part). On every frame I work
  out where each part is on the screen and draw its name there, with a dot and a short line. The
  labels follow the parts while you rotate or zoom.
- **Closing a model** removes it from the scene and destroys everything that belonged to it:
  the model, its camera, its view and its scene. If it was still loading, the loading is cancelled.
- **Code structure:** `core/` for shared code, and `features/models/` split into `data`, `domain`
  and `presentation`.

---

## What I did for performance

The task says performance matters most, so most of my time went here.

1. **Measured first.** I checked every model's triangle count and texture sizes before
   optimising anything.
2. **Shrank oversized textures.** The solar system model had very large textures (up to 4096
   pixels wide). Those alone needed about **89 MB** of GPU memory, more than the other four models
   together. I resized them to at most 1024 pixels: now about **17 MB**, and it looks the same on a
   phone screen.
3. **Draw only when something changes.** If nothing moves, nothing is drawn. That saves the GPU
   and the battery.
4. **Removed an extra drawing pass.** By default Filament draws everything a second time for
   effects like colour correction. I turned it off and let the screen buffer handle the colours
   instead. That saves a lot of GPU work and memory.
5. **No expensive effects.** No shadows, no blur, no anti-aliasing. Just one simple light.
6. **Automatic quality drop.** If the phone can't keep up, the app draws the 3D at 85% (then
   70%) of the screen resolution and lets the screen stretch it. The user barely notices, but
   the GPU does far less work. This only kicks in when it's needed.
7. **Load in the background.** Model files are read off the main thread, and textures load over
   several frames, so the app doesn't freeze while a model appears.
8. **Smaller app.** Code shrinking is on (R8). Both 64-bit and 32-bit phones are supported, since
   many cheap phones are 32-bit.

### Results

All 5 models on screen, one being rotated:

| | Before | After |
|---|---|---|
| Frames per second | 54 | **60** |
| Slow frames (stutters) | 10 | **0** |
| GPU memory | 273 MB | **126 MB** |
| Total app memory | 432 MB | **about 250 MB** |

- **Slow-phone test:** I made the app draw every model 6 times per frame to act like a weak
  phone. It lowered its quality by itself within about 3 seconds and stayed at **44–49 fps**.
- **Memory leak test:** I added 5 models and closed them all, three times in a row. Memory came
  back to the same level each time (about 140 MB), so closing models really frees them.

Measured with Android's `dumpsys` tools and Filament's own GPU timing.

---

## Trade-offs I made

- **Simple lighting.** Models look a little flatter than in a desktop viewer, but they're much
  cheaper to draw.
- **Quality only goes down, never back up** during a session. That stops the picture from
  flickering between sharp and soft.
- **All labels are drawn on one shared layer.** That's faster, but where boxes overlap, the back
  box's buttons can appear over the front box's labels.
- **I didn't simplify the 3D shapes.** I focused on memory first, because that's what hurts most
  on a 2–3 GB phone.

---

## Known issues and limits

- **I haven't tested on a real low-end phone yet.** My test phone is mid-range. The automatic
  quality drop and the smaller textures are there to protect slower phones.
- **Portrait only.** On tablets and foldables, Android 16+ may ignore this.
- Boxes are see-through, so you can see a model behind another box.
- In a very small box, long part names get shortened ("Coarse Adjust…").
- The solar system file contains a "Bronchial tree" label. That's in the provided file, not a bug
  in the app.

---

## What I'd improve with more time

- **Compressed textures** (KTX2): 4–8 times less GPU memory.
- **Simpler meshes** for the heaviest model (Fiagena, 148,000 triangles).
- **Share one copy** when the same model is added twice, instead of loading it again.
- **Raise the quality back up** when the phone has spare power.
- **Automated performance tests** on a real low-end phone.
- **Support screen rotation.**

---

## Tested on

**vivo V2059:** MediaTek MT6785 chip, Mali-G76 GPU, 8 GB RAM, Android 13.

Tests: 37 unit tests, plus 7 tests on the phone that use real two-finger touches to check that
the two modes never mix.

## Build it yourself

```
./gradlew :app:assembleRelease     # release APK
./gradlew :app:testDebugUnitTest   # unit tests
```
