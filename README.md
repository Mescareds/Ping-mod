# Ping Mod

A Java Fabric client mod for Minecraft 26.3.

## Graphics API support

Minecraft 26.3 includes its own experimental Vulkan renderer alongside OpenGL. Ping Mod uses Minecraft's rendering APIs and does not ship a separate renderer or replace either graphics backend. On 26.3, choose **Options → Video Settings → Graphics API** and select **Prefer Vulkan (Experimental)** or **Prefer OpenGL**; Ping Mod's visibility and particle-culling features are intended to work with either backend. The mod does not force a graphics API. Compatibility should still be checked in-game on both settings before treating Vulkan support as fully verified.

The separate Minecraft 1.21.11 project remains OpenGL-only; it does not add Vulkan support or Vulkan-specific dependencies.

## Rendering optimizations

During section builds, **Six-Face Block Check** skips a block model when all six faces are hidden by vanilla rules. For example, matching glass can hide an internal glass face, while glass next to stone leaves the stone visible. Simple models and weighted variants qualify only when every quad has a culling direction. Other models follow the normal rendering path. The separate leaf setting controls checks between opaque leaves. Fluids and block entities are handled separately.

**Section Render Cache** shares snapshot reads within a section build. During the same build, Ping Mod also traces connected open space in horizontal runs to compute which section faces connect. Each worker reuses an 8 KiB stack. Vanilla still handles sparse and fully opaque sections and decides which sections the camera can see. Turning off the cache restores the standard connectivity calculation.

The connectivity implementation draws on [the original Minecraft cave-culling explanation](https://tomcc.github.io/2014/08/31/visibility-1.html) and the idea of [scanline seed filling](https://github.com/erich666/GraphicsGems/blob/master/gems/SeedFill.c). The [headless tests](verification/sections) compare its results with Minecraft 26.3.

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

Gradle combines `mod_version` and `minecraft_version` as `2.0+26.3` for the Fabric metadata and JAR filename. Keep `mod_version` at the base release number. The built mod is `build/libs/ping-mod-26.3-2.0+26.3.jar`.

## Project details

- Mod version: `2.0+26.3`
- Mod ID: `pingmod`
- Minecraft: 26.3
- Fabric Loader: 0.20.1
- Fabric API: 0.168.0+26.3
- Java: 25

## Settings menu

Version 2.0 includes a responsive settings screen designed to adapt to Minecraft's scaled GUI dimensions, with rounded controls and a separate description panel. Existing visibility and particle-culling toggles remain available.

## Adaptive memory management

Ping Mod samples Java heap pressure every 10 seconds. When usage reaches the configured high-water mark, it lowers render distance by two chunks (down to a minimum of six). When usage falls below the low-water mark, it restores the player's preferred distance one chunk at a time. The feature respects manual render-distance changes and restores the preferred value when leaving a world.

Settings are stored in `config/pingmod-memory.properties`:

- `adaptive-render-distance=true` enables or disables automatic adjustment.
- `high-heap-percent=85` sets the pressure threshold (50–95).
- `low-heap-percent=65` sets the recovery threshold (30 to at least 5 points below the high threshold).

This reduces client chunk demand; it does not change the launcher's JVM maximum heap. Multiplayer server TPS remains controlled by the server. Ping Mod's client-side optimizations can help local frame pacing and loading, but cannot speed up a remote server's simulation.


## Bundled libraries and optimizations

- **Lithium 0.26.4 (Minecraft 26.3 / Fabric):** game-logic optimizations. The Ping Mod settings shortcut controls only Lithium's entity-AI optimization group; all other Lithium optimizations remain enabled. Changes to that group require a restart.
- **Cloth Config 26.3.161 (Fabric):** configuration-screen library used by mods that provide settings screens. It is not a gameplay optimization and has no performance toggle in Ping Mod.
- **ModernFix-mVUS 5.27.20-build.2 (Fabric / Minecraft 26.3):** bundled launch, memory, and general performance optimizations. This is a separate nested mod; its own configuration controls are managed by ModernFix. Performance and launch-time effects depend on the system and mod set, so compare measured launch times rather than assuming a gain.
- **ModernFix 5.27.20-build.2 (Fabric / Minecraft 26.3):** bundled performance and memory-use optimization mod. It is included as a separate mod, not merged into Ping Mod; its own mixins and configuration remain managed by ModernFix.

These bundled versions target Minecraft 26.3. Keep them aligned with the supported Minecraft version rather than replacing them with builds for another game release.
