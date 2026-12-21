# Ping Mod

A Java Fabric client mod for Minecraft 26.3.

## Graphics API support

Minecraft 26.3 includes its own experimental Vulkan renderer alongside OpenGL. Ping Mod uses Minecraft's rendering APIs and does not ship a separate renderer or replace either graphics backend. On 26.3, choose **Options → Video Settings → Graphics API** and select **Prefer Vulkan (Experimental)** or **Prefer OpenGL**; Ping Mod's visibility and particle-culling features are intended to work with either backend. The mod does not force a graphics API. Compatibility should still be checked in-game on both settings before treating Vulkan support as fully verified.

The separate Minecraft 1.21.11 project remains OpenGL-only; it does not add Vulkan support or Vulkan-specific dependencies.

## Rendering optimizations

**Cave visibility (26.3)** runs when Minecraft builds a section for rendering. Ping Mod groups adjacent open blocks into rows and checks which section faces connect through those rows. Minecraft still decides which sections to draw. This also works when revisiting saved terrain. Ping Mod leaves cave generation and saved blocks alone. Renderers that bypass Minecraft's `VisGraph` use their own visibility checks.

The standalone checks in `verification/` compare all 36 face pairs with Minecraft 26.3, test projected section coverage across different camera positions and openings, and check real block states on all six sides. Run them on the client classpath with the compiled Ping Mod classes and without a Mixin launcher, so the reference graph stays vanilla.

**Block Culling** uses the existing Six-Face Block Check preference. Enable it under Video Settings or in the Ping Mod menu. It skips individual block models enclosed on all six sides. On Minecraft's terrain renderer, it also looks for opaque terrain throughout the current draw list. A hill, floor or wall can hide entire 16×16×16 sections of a cave or building, even across chunk boundaries.

The check runs from the render camera on each frame. The mod tests up to two candidate depths per direction. It skips a section only when one solid layer covers its full projected bounds, including a safety margin. Windows, transparent blocks, missing meshes and fading sections cannot fill gaps in that layer. Partial sections and uncertain cases stay drawn. Some hidden geometry can remain, especially behind irregular shapes or inside a partly visible section.

Moving the camera doesn't rebuild terrain. The feature leaves world generation, mob logic and block entity settings alone. Renderers that replace Minecraft's terrain draw path, including Sodium, may bypass this optimization.

**Particle culling:** single-quad particles more than 96 blocks from the camera are skipped during render-state extraction. Particle ticking and simulation continue, so distant effects are not frozen or deleted. Vanilla frustum culling still applies. The option can be toggled in Ping Mod's settings or Sodium's mod options when Sodium is installed. It is enabled by default and stored separately in `config/pingmod-particles.properties`.

The covered-block setting remains available in **Options → Video Settings** and is saved in `config/pingmod.properties`.

## Performance work

The section compiler reuses block-state reads within each section build and avoids repeated cache-index calculations. Visibility checks are reused for the current block, block-entity visibility is cached within a game tick, and mob occlusion results are cached with age and movement invalidation. Version 2.0 includes the responsive settings-menu layout and updated rounded controls alongside the existing rendering optimizations. Performance impact varies by scene and hardware; FPS improvements must be measured in-game rather than assumed.

All optimizations retain normal rendering as a fallback if visibility checks fail.

## Requirements

- JDK 25
- IntelliJ IDEA or another Java IDE with Gradle support

## Build

On Windows, run `gradlew.bat build`. On macOS/Linux, run `./gradlew build`.

The built mod jar will be `build/libs/ping-mod-26.3-2.0.jar`.

## Project details

- Mod version: 2.0
- Mod ID: `pingmod`
- Minecraft: 26.3
- Fabric Loader: 0.20.1
- Fabric API: 0.168.0+26.3
- Java: 25

## Settings menu

Version 2.0 includes a responsive settings screen designed to adapt to Minecraft's scaled GUI dimensions, with rounded controls and a separate description panel. Existing visibility and particle-culling toggles remain available.

## Memory settings

Under **Ping Mod Settings → Mods**, drag the RAM slider to choose a startup target. Its right edge matches the current game's maximum Java heap, including fractional GB allocations. At 2 GB or below the slider stays at the allocated maximum. Releasing the mouse saves the choice in `config/pingmod-memory.properties`. Old targets above the current limit are clamped on load.

Turning on **RAM instructions** writes the selected value to `config/pingmod-memory-arguments.txt`. Changing the actual allocation requires setting it in the launcher and restarting Minecraft. The slider adjusts to the new limit at startup. Ping Mod leaves launcher profiles alone.

**Automatic Render Distance** is independent and off by default. Every 10 seconds it checks heap usage. At 85% or higher it reduces the preferred render distance by two chunks, with a minimum of two. Below 65% it restores one chunk at a time. It respects manual changes and restores the preferred distance when leaving the world.


## Bundled libraries and optimizations

- **Lithium 0.26.4 (Minecraft 26.3 / Fabric):** game-logic optimizations. The Ping Mod settings shortcut controls only Lithium's entity-AI optimization group; all other Lithium optimizations remain enabled. Changes to that group require a restart.
- **Cloth Config 26.3.161 (Fabric):** configuration-screen library used by mods that provide settings screens. It is not a gameplay optimization and has no performance toggle in Ping Mod.
- **ModernFix-mVUS 5.27.20-build.2 (Fabric / Minecraft 26.3):** bundled launch, memory, and general performance optimizations. This is a separate nested mod; its own configuration controls are managed by ModernFix. Performance and launch-time effects depend on the system and mod set, so compare measured launch times rather than assuming a gain.
- **ModernFix 5.27.20-build.2 (Fabric / Minecraft 26.3):** bundled performance and memory-use optimization mod. It is included as a separate mod, not merged into Ping Mod; its own mixins and configuration remain managed by ModernFix.

These bundled versions target Minecraft 26.3. Keep them aligned with the supported Minecraft version rather than replacing them with builds for another game release.
