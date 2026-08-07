# Tom's Simple Storage Mod - unofficial 1.21.11 stability fork

> [!IMPORTANT]
> This is an unofficial fork of
> [tom5454/Toms-Storage](https://github.com/tom5454/Toms-Storage), made for
> large Fabric storage networks on Minecraft 1.21.11. It is not an upstream
> release and is not endorsed by the original author. The upstream copyright,
> MIT license, and attribution are preserved.

[![Minecraft 1.21.11](https://img.shields.io/badge/Minecraft-1.21.11-62b47a)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-dbba63)](https://fabricmc.net/)
[![Release](https://img.shields.io/badge/release-2.9.2--perf5.2-blue)](https://github.com/YU322142/Toms-Storage/releases/tag/fabric-1.21.11-2.9.2-perf5.2)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

**[Download 2.9.2-perf5.2](https://github.com/YU322142/Toms-Storage/releases/tag/fabric-1.21.11-2.9.2-perf5.2)** |
[direct JAR](https://github.com/YU322142/Toms-Storage/releases/download/fabric-1.21.11-2.9.2-perf5.2/toms_storage_fabric-1.21.11-2.9.2-perf5.2.jar) |
[SHA-256 file](https://github.com/YU322142/Toms-Storage/releases/download/fabric-1.21.11-2.9.2-perf5.2/toms_storage_fabric-1.21.11-2.9.2-perf5.2.jar.sha256) |
[technical notes](FORK_NOTES.md)

## What this fork fixes

- Avoids repeatedly resolving the same physical inventory in large Create Item
  Vault networks, the behavior that triggered server watchdog stalls.
- Preserves inventory de-duplication with separate logical-key and resolved
  physical-root checks. Priority order remains intact, and distinct physical
  inventories are not merged.
- Shows exact terminal total/free slot counts above 32,767 instead of
  `many/?`, without changing the original six menu data slots.
- Rebuilds long-distance cable and remote-connector networks as staggered
  chunks load after a server restart, without requiring a connector to be
  broken and replaced.
- Restores the Fabric JEI plugin classes for recipe transfer and ghost
  ingredients. JEI remains optional, and REI support is still included.
- Makes JEI crafting transfer quantity-aware and globally allocates overlapping
  ingredient alternatives. A stale terminal cache is refreshed only on a
  failed fast-path attempt, and partial extraction is rolled back safely.

The full implementation details and regression coverage are documented in
[FORK_NOTES.md](FORK_NOTES.md).

## Compatibility

| Component | Supported configuration |
| --- | --- |
| Minecraft | 1.21.11 |
| Mod loader | Fabric; tested with Fabric Loader 0.18.3 |
| Required dependency | Fabric API 0.140.0+1.21.11 or newer compatible build |
| Java | 21 |
| Recipe viewers | JEI 27.4.0.22 and REI 21.11.814 integration included; both are optional |
| Dedicated server | Supported; JEI is not required on the server |

This release is not intended for other Minecraft versions or NeoForge. Use the
same `perf5.2` JAR on the server and every modded client so the exact terminal
capacity synchronization is available everywhere.

## Installation and upgrade

1. Back up the world before changing server mods.
2. Stop the server and clients, then remove every older Tom's Storage JAR from
   each `mods` directory.
3. Install the `perf5.2` JAR and a compatible Fabric API build on the server and
   every client.
4. Install JEI or REI on clients only if a recipe viewer is wanted. Neither is
   required for dedicated-server startup.
5. Start the server normally. No world conversion or block replacement is
   required.

Released JAR SHA-256:

```text
84D983B63C870B3E46980E490B00773933C347A589D3E6DABE4DC47CB22AE1B3
```

## Verification

The current release passed:

- a clean Fabric `remapJar` build;
- dedicated-server initialization without JEI;
- client startup with JEI 27.4.0.22 and no broken Tom's Storage JEI entrypoint;
- quantity-aware recipe allocation regressions for repeated and overlapping
  ingredients;
- the 2,068-candidate inventory de-duplication regression harness;
- distribution inspection confirming JEI and REI integration classes, no
  bundled JEI implementation, no duplicate ZIP entries, and the MIT license.

## Original mod

![Tom's Simple Storage Mod banner](banner.png)

Tom's Simple Storage Mod is a vanilla-style storage mod created by tom5454.
The original feature set includes:

- Storage Terminal and Crafting Terminal
- Inventory Connector
- Open Crate
- Wireless Terminal
- Filtered Connectors
- Inventory Hopper

Terminals can also work on Create contraptions when
[Create Contraption Terminals](https://www.curseforge.com/minecraft/mc-mods/create-contraption-terminals)
is installed.

![Terminals on a Train](https://cdn.modrinth.com/data/gOPAFzp0/images/3f9eaa8b5f8decb0d119381f933403e219236efc.png)

Original project pages:

- [GitHub](https://github.com/tom5454/Toms-Storage)
- [CurseForge - NeoForge](https://www.curseforge.com/minecraft/mc-mods/toms-storage)
- [CurseForge - Fabric](https://www.curseforge.com/minecraft/mc-mods/toms-storage-fabric)
- [Modrinth](https://modrinth.com/mod/XZNI4Cpy)

Mod spotlights:

- [Tom's Simple Storage Mod spotlight](https://www.youtube.com/watch?v=UoIi5q8kyo8)
- [Tom's Simple Storage Mod tutorial](https://www.youtube.com/watch?v=RwRKNhZ7uec)
- [Rockit14's spotlight](https://www.youtube.com/watch?v=nW5ElcWiC3c)

## License, attribution, and support

The upstream project is copyright (c) 2020 tom5454 and is distributed under the
[MIT License](LICENSE). Fork-specific changes use the same license. This fork
is provided without warranty.

Do not report fork-specific problems to the upstream author. When reporting a
problem to the fork maintainer, include the `perf5.2` version, Fabric Loader and
Fabric API versions, the crash report, and the relevant section of
`logs/latest.log`.
