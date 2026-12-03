STEP 1 - SHOW ONE 3D MODEL ON SCREEN

====================================

 AFTER THIS STEP ONE COMMIT WHAT YOU SEE WHEN YOU OPEN THE APP
----------------------------------
A dark grey screen with ONE 3D model in the middle: the light bulb (Bulb.glb).
It is centred, fully visible, and lit like it is standing in sunlight.
No buttons yet, no touch yet. That comes in later steps.

Goal of this step: prove that we can take a .glb file and draw it on the phone.
This is the hardest part for me. Everything after this builds on it.

I use Google's 3D library "Filament" to read the .glb file and draw it into
one SurfaceView that fills the screen.


THE 3D WORDS I COME TO KNOW, EXPLAINED LIKE MAKING A MOVIE
-------------------------------------------
Engine       = the film studio. It talks to the phone's graphics chip (GPU) and
creates everything else. We have ONE for the whole app.

Scene        = the stage. A list of things to draw: the model + the lights.

Camera       = where we film from. It stands in front of the model and looks at
its centre. "Field of view" (45 degrees) = how wide the lens is.

View         = "film THIS scene with THIS camera and show it in THIS rectangle
of the screen". That rectangle is called the "viewport".
Every model gets its own View. Later, 5 models = 5 Views,
each in its own box, all on the same screen.

Renderer     = the projector. It draws each frame.

SwapChain    = the screen the projector shines on. It is the drawing buffer of
our one SurfaceView.

Directional light = the sun. Parallel rays coming from one direction.

Ambient light     = soft light from all directions, so the dark side of the
model is not pitch black. We describe it with just 3
numbers (no image file), which saves memory.

WHAT WE DID, STEP BY STEP
-------------------------
1. Inspected the 5 model files first (before writing any code).
   Why: on a cheap phone, model size decides speed. We found:
    - Fiagena has the most triangles (~148,000).
    - Microscope has the most parts (123 meshes, 21 materials).
    - solarsystem has very big textures (one is 4096 x 2048). These need about
      90 MB of graphics memory. We need to shrink them .
    - Bug in the given file: solarsystem has a label "Bronchial tree"
      (copied by mistake from the Lungs model). Good to mention in the README.

2. Renamed the package from com.gautam.Infusory to com.gautam.infusory.
   Why: Android/Kotlin package names are always lowercase.

3. Copied the 5 .glb files into app/src/main/assets/models/.
   Why: the task says to bundle them inside the app.

4. Added Filament to Gradle (filament-android + gltfio-android, version 1.81.0).
    - filament = the 3D engine.
    - gltfio   = reads .glb files and has ready-made materials.

5. Told Gradle to store .glb files UNCOMPRESSED in the APK (noCompress "glb").
   Why: then Android can "memory-map" the file. The phone reads the file
   straight from the APK as needed, instead of copying 5 MB into Java memory.
   Less memory = fewer garbage collection pauses on low-end phones.

6. Wrote the code (5 small files):

   InfusoryApplication.kt
   Loads Filament's code once when the app starts.
   Why there: it must happen before any 3D code runs.

   core/util/AssetManagerExt.kt  ->  mapAsset()
   Reads a .glb from the APK using memory-mapping (see point 5).

   core/render/SceneRenderer.kt  (the boss of all 3D)
    - Creates the ONE Engine, ONE Renderer, ONE SwapChain.
    - Creates the sun + ambient light, shared by every model.
    - addModel(): turns .glb bytes into a 3D model and shows it.
    - Render loop: only draws when something changed ("dirty" flag).
      A game redraws 60 times a second even when nothing moves. We don't.
      Idle screen = no GPU work = no battery drain, no heat.
    - Pauses drawing when the app goes to background, resumes when back.
    - destroy(): frees every GPU object, in reverse order of creation.

   core/render/ModelInstance.kt  (one model)
    - Holds the model's own Scene, Camera and View.
    - "Fit into unit cube": models come in different sizes (metres,
      centimetres). We shrink/grow each one to fit a 2x2x2 box at the
      centre. Then ONE camera setup works for EVERY model.
    - Places the camera at exactly the distance where the whole model fits.
    - setViewport(): which rectangle of the screen this model draws into.
      If the rectangle is tall, it fits the width; if wide, it fits the
      height. So the model always fits, even after you rotate the phone.
    - Turns shadows off (shadows are the most expensive effect).

   features/viewer/presentation/viewer/ViewerScreen.kt
    - Puts the SurfaceView on screen (inside Compose).
    - Loads Bulb.glb on a background thread (Dispatchers.IO), then hands
      it to Filament on the main thread.
    - Connects the renderer to the screen's lifecycle: pause, resume,
      and free everything when the screen is closed.

   MainActivity.kt
   The ONLY Activity. It just shows ViewerScreen.

STEP 2 - "ADD MODEL" BUTTON + LIST OF THE 5 MODELS
==================================================

WHAT YOU SEE WHEN YOU OPEN THE APP
----------------------------------
- An empty dark screen with an "Add model" button (bottom-right).
- Tap it -> a sheet slides up from the bottom: "Choose a model" with
  Bulb, Fiagena, Lungs, Microscope, Solarsystem.
- Tap a name -> the sheet slides away and that model appears.
- Tap again and pick another -> a second model appears, slightly shifted.
  You can add all 5 (or the same one twice). They overlap; where one box is
  empty you see the model behind it.
- No moving or resizing yet. That is Step 3.

Tested on the phone (vivo V2059): list shows all 5, adding works, all 5
models on screen at once, no crash.


THE BIG IDEA IN ONE SENTENCE
----------------------------
The ViewModel keeps a LIST of the models on screen (the "state"); the 3D
layer simply makes Filament match that list.
