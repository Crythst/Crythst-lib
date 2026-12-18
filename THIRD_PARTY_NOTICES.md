# Third-party notices

Crythst is released under the MIT License; see `LICENSE`.

## Build / runtime APIs (not bundled)

- **Fabric Loader / Fabric API / Fabric Loom** — Apache License 2.0.
- **Minecraft** — Mojang Studios / Microsoft; compile/runtime dependency, not
  distributed. Test textures under `assets/crythst/textures/test/**` are
  Minecraft-derived fixtures, excluded from the release jar.
- **JOML** — MIT; provided by Minecraft at runtime.
- **Create-Fly** — `compileOnly` via JitPack; not in the runtime jar.

## Adapted code

- **EnderTech** — Copyright (c) 2026 Mikaple. Portions of special rendering
  under `io.mikaple.crythst.client.render` are adapted from EnderTech.

## Related project

- **Crythst-quasar** — https://github.com/Crythst/Crythst-quasar; physics,
  structures, portals and related rendering/sync implementation.
