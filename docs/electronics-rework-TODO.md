# Electronics rework: working TODO

Plan: `docs/electronics-rework.md`. Branch: `electronics-yay` (NTM only, other mods via mixins / NTM compat code).
Everything is implemented inside NTM. AE2 is on the compile classpath (full dev jar); OC only as API, OC internals
get patched by late mixins with string targets (`src/mixins/java/com/hbm/mixin/late`, `mixins.hbm.late.json`).

User decisions made during implementation:
- Lithograph shape: a box 3 wide x 4 tall x 11 long (was 15, then 9; 3x4x11 per the user's pixel-art reference,
  2026-12-20). The FEL beam enters ONLY the front end face (the end facing the placer, where the model has its window),
  middle column, and ENDS inside the machine (beam height = FEL core y + 1). One FEL feeds one lithograph.
  Ports: 3 per long side at y+1, along -4 / +3 / +4 (front = +). The user's brief says "4 in/out slots on each side",
  the pixel art shows 3: went with the pixel art.
- Built block by block like the fusion reactor: `struct_lithograph_core` + casing (steel block, polarized glass,
  deco steel), hologram via RenderMultiblock, NEI ConstructionHandler. Ports: new ModulePortMan* system + port texture.
- Recipe selection like the supercomputer: `LithographExposureRecipes` (hbmLithograph.json) has one recipe PER COOLANT
  (water / cold PFM / helium-4); the wafer decides the kind. Chem plant and assembler lithography recipes are grouped
  by FLUID too (user decision, 2026-12-19): coat, etch x etchant, strip; dice, package (+hf, mo), downgrade. They are
  dynamic recipes (`IDynamicRecipe`, `LithoRecipeParts`) registered in `registerPost`, not in the JSON files.
- Lithograph outputs: 4 slots (perfect/cursed, normal, damaged, scrap); start requires room for every outcome.
- Digamma branch hidden from NEI (items via NEIConfig, recipes via NEIGenericRecipeHandler / NEIUniversalHandler).
- Chips: textures from items/circuit.chip.png with a unique lid each (texturetools/chiptextures.py).
- ME bridge uses AE2's own icons at runtime (no files copied) when AE2 is loaded.
- GUI and item textures composed from existing NTM assets (ClankerTools/texturetools/lithotextures.py).
- 3D model done 2026-12-20 by GPT 6.3 Astra (ClankerTools/modeltools, af5fbd6): RenderLithograph, groups Frame/Glass/
  Carriage/Stage/Beam/Halo/Plasma; running animation keys off STATUS_RUNNING; rear ladder via HbmPlayerProps.isOnLadder.
- Do not commit unless the user asks.

## Phase 0-3: lithography (done, compiles; not yet tested in game)
- [x] `util/ChipQuality`, `handler/oc/OCQuality`
- [x] `ItemCircuit`: CHIP_LOGIC, CHIP_DENSE, CHIP_DIGAMMA appended (+ quality tooltip), textures generated
- [x] `LithographyRecipes`: CrystalKind, Coolant; chem plant (photoresist, coat, etch, strip), assembler (bare wafers,
      masks, dicing, packaging, the lithograph itself), precass masks (528, blueprint-free), cyclotron implantation (528)
- [x] Items: `ItemLithoWafer` (phases clean/coated/exposed/implanted), `ItemLithoCrystal`, `ItemPhotomask`, `ItemCircuitDamaged`
- [x] Fluid PHOTORESIST, lang en/ru (appended at the end of the lang files)
- [x] Old chip recipes removed (ass.chipBismoid/chipQuantum/gasChip/hfChip/molyChip, precass.chip_bismoid/chip_quantum)
- [x] ModuleMachineBase.canFitOutput compares NBT
- [x] Lithograph: `MachineLithograph` (now 3x4x11, 6 side ports), `TileEntityMachineLithograph`
      (exposure, single roll on last layer, coolant like supercomputer, SPEED/EFFECT/POWER, maturity, beam loss scraps,
      masks reusable since 2026-12-19, no wear), container, GUI (`gui_lithograph.png` generated), NEI `LithographyHandler`
- [x] FEL feeds `IFELReceiverBlock`/`IFELReceiver` (api.hbm) and passes through; up to 5 receivers, no reach lost inside them
- [x] GUI shows the layer of the wafer in the machine; coolant running out mid-exposure scraps the wafer
- [x] Downgrade (assembler): damaged finished wafer + mask of the lower kind -> imprecise finished wafer of the lower kind
- [x] Centrifuge recycling (silicon, gold, dopant), expensive mode doubles photoresist
- [x] Shredder recycling of damaged wafers, crystals and chips (silicon nuggets)
- [x] 528 precass masks: bismuth/quantum masks need the `528.chip_bismoid`/`528.chip_quantum` blueprints

## Phase 4-5: OC quality and AE2 cells (done, compiles)
- [x] Soldering station writes the worst-chip quality into OC outputs; damaged rejected for tier 3 / APU / server
- [x] OC microchip T2 needs CHIP_LOGIC (damaged variant allowed), T3 needs CHIP_BISMOID
- [x] AE2 storage components and ae2fc fluid parts need stage chips (logic/logic/bismoid/quantum/gaas/gaas/dense/dense)
- [x] Late mixins (OC loaded): DriverCPU.getCallBudget, DriverMemory$.amount, DriverFileSystem$ speed
- [x] Perfect-only recipes: precass crystal circuit (perfect quantum chips), 16384k item/fluid components (perfect dense chips)
- [x] Overclock: `RecipeOverclock` (perfect cpu/apu/gpu/ram + 2 tantalum capacitors), +25% perf; `MixinOCMachine` +50% energy per part
- [x] Cursed: `MixinOCMachine` (budget 40-140% every 3 s, "memory corrupted" crash ~1/20 min per part, digamma 4 blocks),
      `HazardTransformerCursed` (inventory digamma), digamma microchip variants T2/T3, tooltips for OC part quality
- [x] Crafting table: early mixin `MixinCraftingManager` (mixins.hbm.json) applies worst quality to OC results and refuses
      damaged ingredients for tier 3 / APU / server; `ItemCraftedEvent` as a fallback
- [x] GPU drawing limits scale with chip quality (`resolveInvokeCosts` budget cost / quality)

## Phase 6-8: ME Data Bridge (done, compiles, jar builds; not yet tested in game)
- [x] `handler/mebridge/MatterPatterns` (NTP1 format, secret world key in `WorldSavedData`, crafting-table recipe tree,
      depth 6, 64 KB cap with sha256 references)
- [x] `BridgeStorage` (index, LRU hot cache, commit/fetch queue, rules max/void/quota, triggers, log, stats, NBT)
- [x] `BridgeMEInventory` (AE2 IMEInventoryHandler), `TileEntityMEBridge` (ICellContainer + own grid node, idle power
      2 AE/t + 1 AE/t per 100k items, voided items corrected via postAlterationOfStoredItems; OC component `ntm_me_bridge`)
- [x] `BlockMEBridge` (meta 0-2 = tier 1-3: 1k/8k/64k types, 32/128/512 KB cache), assembler recipes (logic/bismoid/quantum chips + AE2 processors)
- [x] Reference floppy "MEArchiver" (`assets/hbm/disks/mearchiver`: me-archiver.lua + README.txt), recipe floppy + logic chip
- [x] GPU compute: mixins `MixinOCGraphicsCard` (hash / computeBudget callbacks) + `MixinOCDriverGraphicsCard` (quality)
- [x] Bridge: `lost` flag (wrong supply / `reportLost`), OC signals `me_request` / `me_trigger` to subscribed computers,
      stats bytesPerType / opsPerSecond / lostTypes; archiver waits for `me_request`, reports lost patterns
- [x] GPU: `findDuplicates`, `compare`
- [x] Bridge: MENetworkCellArrayUpdate on priority change
- [ ] Quests (ClankerTools/questtools): needs the new items in the dev world registry first (run the game once)
- [ ] In-game test pass (dev env has no OC/AE2 runtime: test in the NTNH Dev instance with the built jar)

## Review fixes (GPT-6.3 Astra review)
- [x] Bridge: drop keeps the index, player-only write-off of lost types, exact type identity (canonical NBT hash +
      equality check), node active -> cell array update, leases, archiver writes verified, server-thread-only pattern
      generation + hash-checked supply, world key before cache, 24 KB pattern cap vs 64 KB+ caches, side-effect free
      simulate, quotas persisted + per player, dirty flag for OC changes, depth limit emits hash references
- [x] Lithograph: GaAs package variants no auto-switch loop, scrap keeps its real layer (strip/recycle only),
      progress bound to the wafer, fluid ID slot, buffer sized to consumption, beam grace after load, beam entry check,
      GUI cursed display
- [x] OC: untagged tier 2+ parts count as imprecise, soldering never merges unequal tags, ram3 allowed for damaged,
      tier 1 digamma microchip, mixins.hbm.json refmap, NBTStack JSON meta
- [x] AE2 molecular assemblers follow the quality rule: late mixin `ae2.MixinAE2PatternHelper` (pattern output, substitution check)

## Review 2 (GPT-6.3 Astra High, commit de916ac), 2026-12-19
- [x] No auto-switch between lithography recipes with different fluids (it voided the tanks); stripping manual
- [x] Upgrades are locked for an exposure (changing them restarts it); chances, speed, power from one `Exposure`
      object for server and GUI (LEDs, Shift breakdown), fractional chances (`nextDouble`), coolant amounts from the recipe
- [x] Blocked output slot shown in the GUI, own status for a full heated-coolant tank, ruined exposures stay on screen
- [x] Mask and wafer must match on insertion, mismatched wafer extractable; container shift-click uses the machine's slot rules
- [x] NEI: one exposure page per layer, dynamic recipes show linked input/output variants, downgrade one recipe per pair,
      photomask as a tool ("not used up"), hidden-recipe check cached, digamma scrap hidden in shredder NEI (GUI transfer rect removed on request)
- [x] Wafer tooltip: next step; damaged chip tooltips per type; soldering station shows result quality and why it stops,
      shift-click picks the group a recipe fits
- [x] Recycling only returns what went in; quality metadata width pinned (`ChipQuality.META_RANGE`)
- [x] FEL re-checks its target on every trace; SILEX wave drawing shared (`GuiInfoContainer.drawWave`)
- [x] Bridge data in `BridgeSavedData` (per-bridge file, item/tile keep the id, bound to one position), per-player write-off
      with revision + AE2 build permission, full NBT in type ids, signals outside the lock, node owner + saved node data,
      recipe needs AE2 and OC, right-click status
- [x] OC: one quality rule for crafting table and AE2 (overclock as the only exception), explicit OC tier table, APU graphics
      part quality, cursed budget normalization, GPU argument checks/limits, HDD speed single injection (was out of the cost table for overclocked HDD3)

## Bridge rework (user decision 2026-12-19): the bridge is only a connector
- [x] Capacity = data blocks on OC drives: 1 KB per 1,024 items (`BridgeStorage.ITEMS_PER_BLOCK`), at least one per type;
      store/ack, free, random verify (wrong or missing -> type frozen until the block comes back); at most 16 unconfirmed
      blocks, unconfirmed > 30 s freezes the type; nothing in or out without a running archiver
- [x] Removed: tiers (old tier 2/3 items are the same bridge), recipe patterns (`MatterPatterns` -> `MatterBlocks`), hot cache,
      fetch, lost/retry, quotas, triggers, log, GPU compute callbacks; kept: limit/void rule, priority, paged listTypes, stats
- [x] Archiver: one file per block in /home/me-archive/<bridge id>; README rewritten
- [x] Old bridge data (format 1) is migrated: every block is handed out as a new store request
- [x] Block layout with shared parts (mod 192 B, item 256 B, type 384 B, manifest text) and 64 B noise: the floppy keeps
      ~1.5 KB per 1,024 items, a fully deduplicating archiver ~0.07 KB (about 20x); checks within 3 s, stats show
      naive bytes and the average answer time
- [x] Rebalance (2026-12-22, replaces the numbers above): 64 items per block (config 21.08_meBridgeItemsPerBlock), parts mod 128 B,
      item 192 B, type 320 B, noise 256 B (best archiver ~6x the floppy), at most 128 unconfirmed blocks; older data is migrated
- [x] Block ids unique per allocation, frees confirmed with freed(id), freeze per failed block, screwdriver unlock for rules/priority
- [ ] Balance in play: tier 3 HDD ~175k items (floppy) to ~1M (everything shared); AE2 16k = 130k, 64k = 520k, 1024k = 8.4M
- [ ] Measure the floppy archiver's speed in game: needs at least 4-5 blocks/s with a full queue, or types freeze
- [ ] Expensive mode keeps the lithograph core recipe the same on purpose (it gates everything after logic chips)

## In-game test feedback (2026-12-19), all done except where noted
- [x] Creative machine block placed with its near end on the clicked block (offset 4; core hologram uses a 0-offset instance)
- [x] Scrap no longer ejected: 4 output slots, start needs room for every outcome
- [x] Coolant picked by recipe (3 coolant recipes), fluid identifier slot removed
- [x] Unified recipes grouped by fluid (chem plant, assembler, lithograph)
- [x] FEL shows LIVE (not ERR) when it feeds a lithograph
- [x] Slot validation for automation, shift-click routing (slot hint tooltips removed again on request, 2026-12-19)
- [x] Overdrive upgrade; exposure 1.5x faster
- [x] Bridge tooltip split into lines; bridge uses AE2 icons
- [x] New chip textures (logic, dense, digamma); wafers and crystals kept
- [x] Digamma branch hidden from NEI
- [x] NTM recipes and the chip system: the user meant "bismoid circuit needs the bismuth crystal", which already holds (old chip recipes removed, chips only from lithography); no quality effects on NTM recipes wanted
- [ ] Changing the casing layout later: edit MachineLithograph.part()/parts() (hologram, assembly, drops and NEI follow)

## Lithography cleanup (user decision 2026-12-22, replaces the notes above on masks and unified recipes)
- [x] Photomasks removed (item, recipes, slot, textures); the slot takes blueprints like in every other recipe machine
- [x] Dynamic recipes (`IDynamicRecipe`, `LithoRecipeParts`) removed: ordinary recipes in the JSON files with auto switch groups
- [x] Short "Next: ..." tooltips; scrap has one state (layer 0), so there is one strip recipe for it per kind
- [x] 528: bare bismuth/quantum wafers need the `528.chip_bismoid` / `528.chip_quantum` blueprints the masks needed before
- [x] Bridge: types stay frozen for the whole migration; archiver writes to a temp file, frees only while its drive is there
- [ ] In game: auto switch in the chemical plant and assembler, lithograph GUI

## Full PR review (2026-12-22), all findings fixed
- [x] Bridge: frees wait for a save, checks take turns with other requests, ack needs a pull, limits on rules and open frees
- [x] Bridge: write-off removes only lost blocks and checks the rest, damaged file keeps the bridge offline, moved bridges keep their data
- [x] OC quality: autocrafter and AE2 terminals follow the rule (`QualityRecipe`, `MixinAE2Platform`), disassembler too (`MixinOCItemUtils`), parts without a tier carry no tag
- [x] Lithograph drops with any breaking method; GaAs recycles into GaAs; digamma no longer scales with the stack size
- [x] Damaged chips only fit parts whose quality does something; refused by generic recipe machines and ProjectRed benches too
- [ ] In game: ProjectRed project bench and auto crafting bench with damaged microchips
- [ ] In game: craft an OC part from perfect chips in the ME crafting terminal and the autocrafter, break the lithograph with TNT
