# Ping Mod 2.0+1.21.11

This is the Fabric build for Minecraft 1.21.11. It hides a block only when full solid blocks enclose it on all six sides, preserving side-visible blocks. Transparent blocks do not count as covers. This block optimization also works in spectator mode. Fully enclosed block entities are skipped, and mobs fully hidden behind solid blocks are skipped in normal play while remaining visible in spectator mode.

**Particle culling:** single-quad particles more than 96 blocks from the camera are skipped during render-state extraction. Particle ticking and simulation continue, so distant effects are not frozen or deleted. Vanilla frustum culling still applies. The option is enabled by default and can be changed from the Ping Mod settings screen or Sodium's mod options. It is stored in `config/pingmod-particles.properties`.

The covered-block setting is available in **Options → Video Settings**, in Sodium's video settings when Sodium is installed, and from the **HCB** title-screen button. It is stored in `config/pingmod.properties`.

The section compiler reuses block-state reads during each section build, caches the results used by neighbor visibility checks, and avoids repeated cache-index calculations. Block-entity visibility results are reused within a game tick, and mob occlusion results are cached with age and movement invalidation. Version 1.8.0 adds configurable distant-particle render culling without changing particle simulation.

Build with JDK 25 and Gradle 9.8.2. The mod itself targets Java 21. Run `gradle -p versions/1.21.11 build` from the repository root. The built mod is `versions/1.21.11/build/libs/ping-mod-1.21.11-2.0+1.21.11.jar`.


## Settings menu

Version 1.8.0 introduces a two-column settings screen with a charcoal translucent background, rounded preview and description panels, and a red accent palette. Selecting a setting updates the description panel. Existing visibility and particle-culling toggles remain available.

## Adaptive memory management

Ping Mod samples Java heap pressure every 10 seconds. When usage reaches the configured high-water mark, it lowers render distance by two chunks (down to a minimum of six). When usage falls below the low-water mark, it restores the player's preferred distance one chunk at a time. The feature respects manual render-distance changes and restores the preferred value when leaving a world.

Settings are stored in `config/pingmod-memory.properties`:

- `adaptive-render-distance=true` enables or disables automatic adjustment.
- `high-heap-percent=85` sets the pressure threshold (50–95).
- `low-heap-percent=65` sets the recovery threshold (30 to at least 5 points below the high threshold).

This reduces client chunk demand; it does not change the launcher's JVM maximum heap. Multiplayer server TPS remains controlled by the server. Ping Mod's client-side optimizations can help local frame pacing and loading, but cannot speed up a remote server's simulation.
