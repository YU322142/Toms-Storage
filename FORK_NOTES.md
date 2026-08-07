# Unofficial stability/performance fork

This branch is based on the upstream `1.21.11` branch at commit `8c6243e`
(`Re-enabled REI support on 1.21.11`). Its purpose is to keep large modded
storage networks responsive without weakening Tom's Storage inventory
de-duplication rules.

## What changed

- Inventory candidates are reduced in two stages. A cheap canonical tracking
  key collapses members of the same multiblock inventory before platform
  handlers are resolved; a second resolved physical-root check preserves the
  upstream alias/proxy de-duplication behavior.
- Create Item Vault members use their controller position as the canonical key,
  with dynamic controller refresh and unloaded-chunk guards.
- Connector rebuilds use exact topology snapshots. Unchanged networks retain
  their existing access list, while inventory, proxy, filter, and remote-link
  changes still invalidate the snapshot.
- Filter revisions invalidate cached inventory views, and platform slot-offset
  tables tolerate temporarily unavailable handlers.
- Large terminal scans use bounded worker execution and avoid repeatedly
  restarting the complete network scan.
- Terminal total/free slot counters use the existing terminal update payload to
  carry complete non-negative 32-bit values while preserving the original menu
  data-slot layout for older clients. New clients no longer show the old
  `many/?` sentinel above 32,767 slots.
- Fabric release builds include the declared JEI plugin classes again while
  keeping JEI an optional, compile-only integration dependency.
- Crafting-terminal recipe transfer uses vanilla's capacity-aware matching over
  exact stack variants, including custom ingredients. It retries stale cache
  misses through the existing bounded tracker scan, blacklists visible but
  non-extractable variants, and rolls back every partial extraction.
- Cable scans that stop at an unloaded chunk are marked incomplete and retried
  at most once every 100 ticks. Remote connectors register as they load and
  stale channel memberships are rejected, so staggered chunk loading after a
  server restart can rebuild the complete graph without replacing a block.

Priority order remains part of candidate selection: the highest-priority route
is considered first, and distinct physical inventories remain distinct.

## Verification

The branch has been checked with:

- Fabric `remapJar` for Minecraft 1.21.11.
- Fabric dedicated-server startup without JEI, through mod initialization and
  the first-run EULA check.
- Fabric client startup with JEI 27.4.0.22 via `-DuseJei=true`, with no broken
  Tom's Storage JEI entrypoint reported.
- Quantity-aware crafting allocation checks covering repeated ingredients and
  overlapping alternative sets.
- Distribution inspection: all declared Tom's Storage JEI plugin classes are
  present, no `mezz/jei` classes are bundled, and the ZIP has no duplicate
  entries.
- NeoForge `compileJava`.
- Terminal menu compatibility: both the base and modified menus register six
  data slots, while exact counters travel as optional NBT integer fields.
- The dependency-free regression harness in `tools/regression`, including
  2,068 candidates sharing one Create controller and two different logical
  routes resolving to the same physical root.

The regression harness can be run with JDK 21 from the repository root. In
PowerShell:

```powershell
$out = Join-Path $env:TEMP 'toms-storage-dedup-regression'
javac -d $out `
  NeoForge/src/platform-shared/java/com/tom/storagemod/inventory/InventoryDeduplicator.java `
  tools/regression/InventoryDeduplicatorRegression.java
java -cp $out com.tom.storagemod.inventory.InventoryDeduplicatorRegression
```

## License and attribution

The upstream project is copyright (c) 2020 tom5454 and is distributed under
the MIT License. The original copyright notice and permission notice are kept
unchanged in [LICENSE](LICENSE), and the fork-specific modifications are
distributed under the same license. This fork is provided without warranty, as
described in that license.

Upstream project: <https://github.com/tom5454/Toms-Storage>
