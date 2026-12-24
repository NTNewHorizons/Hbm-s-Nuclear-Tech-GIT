# NTNH Electronics Rework: Photolithography, Chip Quality and Programmable ME Storage

*Full design document. Source: NTNH issue #318 "More realistic chip making" (proposed by k97j9kdmsj-del, the FEL idea by sushio4), extended into a pack-wide electronics rework.*

---

## Table of contents

1. [Why this rework exists](#1-why-this-rework-exists)
2. [Terms used in this document](#2-terms-used-in-this-document)
3. [Where everything sits in the progression](#3-where-everything-sits-in-the-progression)
4. [Idea 1: Photolithography](#4-idea-1-photolithography)
5. [Idea 2: Chip quality drives OpenComputers performance](#5-idea-2-chip-quality-drives-opencomputers-performance)
6. [AE2 storage cells become more expensive and later](#6-ae2-storage-cells-become-more-expensive-and-later)
7. [Idea 3: Programmable ME storage (the ME Data Bridge)](#7-idea-3-programmable-me-storage-the-me-data-bridge)
8. [Game modes: normal, expensive, 528](#8-game-modes-normal-expensive-528)
9. [Implementation notes](#9-implementation-notes)
10. [Implementation phases](#10-implementation-phases)
11. [Deferred ideas](#11-deferred-ideas)
12. [Design decisions log](#12-design-decisions-log)

---

## 1. Why this rework exists

Electronics progression in NTNH is currently scattered: every mod has its own circuit tiers and nothing ties them together. Silicon chips in particular are far too simple: you press a silicon billet with a circuit stamp made at an anvil and you are done.

The goal is **one clear electronics ladder that runs through every mod of the pack, with NTM as the glue**:

```
redstone circuits
  -> redstone microcircuits (ProjectRed)
  -> vacuum tubes
  -> analog circuit boards
  -> silicon chips from the press (integrated / military grade boards, OC tier 1)
  -> basic photolithography, basic processors (OpenComputers tier 2)
  -> advanced photolithography, early AE2 (storage cells, OC tier 3)
  -> quantum crystals, late AE2
```

The rework consists of three connected ideas:

1. **Photolithography.** A large multiblock fed by the Free Electron Laser (FEL) makes the crystals that advanced chips are built from. Each chip tier needs its own crystal, and each crystal kind needs its own FEL laser crystal.
2. **Chip quality.** Every lithography run produces perfect, imprecise or damaged crystals. The quality of the chips decides how well the OpenComputers parts made from them perform.
3. **Programmable ME storage.** OpenComputers servers can store AE2 item data through an archiver program the player writes in Lua. It is an alternative to expensive storage cells: harder to set up, but more flexible and available earlier.

The whole rework is implemented **inside NTM**. Other mods (OpenComputers, AE2) are touched only through NTM's existing compat layer and Mixins (UniMixins is available), so no forks of other mods are needed.

---

## 2. Terms used in this document

| Term | Meaning | In game |
|---|---|---|
| **Wafer** | A disc of silicon (or another substrate) | Goes through the lithography chain |
| **Crystal (die)** | One piece cut from a finished wafer, carrying the finished circuit | The product of lithography. Has a **kind** and a **quality** |
| **Chip** | A crystal in a package with bond wires | CHIP, CHIP_BISMOID, CHIP_QUANTUM, GASCHIP, ... |
| **Circuit board** | A board soldered from chips | BASIC (integrated), ADVANCED (military grade), BISMOID (versatile), QUANTUM, ... |
| **Layer** | One coat -> expose -> etch cycle | Harder crystals need more layers |

How real photolithography works, in short: a wafer is coated with light-sensitive resist, a laser projects the pattern onto it, the exposed resist is developed and the wafer is etched. This repeats for every layer of the circuit. The finished wafer holds hundreds of copies of the circuit; it is cut (diced) into crystals, and each crystal is packaged into a chip.

**Core principle:** the lithograph produces a crystal of a certain kind and quality; each crystal kind is packaged into its own chip, and each chip goes into its own circuit board. **The harder the crystal was to make, the better the chip and the board.**

---

## 3. Where everything sits in the progression

Numbers below are the **prerequisite depth** of quests in the NTNH questbook (normal mode): the length of the longest chain of prerequisites, where quests with OR logic count only their shallowest prerequisite. It is a measure of order, not of time. (Tool: `ClankerTools/questtools/qdeps.py`.)

| Quest | Depth | Meaning for the rework |
|---|---|---|
| Microchip (press) | 22 | Press chips stay as the step before lithography |
| Integrated Circuit (BASIC), Military Grade (ADVANCED), ME Drive | 23 | ADVANCED comes **before** the FEL, so it stays on press chips |
| **FEL and SILEX** (CO2-Desh crystal, infrared), **Cyclotron** | **24** | Lithography starts here; the cyclotron is used in 528 mode |
| **Precision Assembly Machine**, FEL laser crystals, OC CPUs | 25 | FEL crystals for lithography |
| Bismuth, Versatile Integrated Circuit (CHIP_BISMOID), Technetium-99 | 26 | Visible beam |
| **AE2 Storage Components**, Versatile Circuit Board, OC Servers | 27 | **First AE2 storage cells** |
| Fusion Reactor | 29 | |
| Ionized Particles, Helium-4, Watz; Gallium Arsenide (space) | 30 | The X-ray beam needs space travel (Ike/Moho) |
| Ferric Schrabidate, Solid State Quantum Processor | 31 | |
| **CMB Steel** -> CMB laser crystal (UV) | 32 | UV becomes available right after the first quantum chips |
| Quantum Processing Unit, Quantum Computer | 32 | |
| Hafnium (space, Dres) | 33 | |
| Particle Accelerator | 33 | Too late to be used by lithography |
| Crystal Circuit Board | 34 | Not affected (comes from the 0G Assembler and cargo landing pad) |
| Spark (DNT, gamma), Digamma (DRX) laser crystals | 36 | Endgame |

Key consequences:

- Press chips stay as the step before lithography (BASIC, ADVANCED and OpenComputers tier 1).
- The first lithography crystal opens together with the FEL.
- **The ME Data Bridge (idea 3) opens before the first AE2 storage cells**, so the programmable path is genuinely the "earlier" path.
- In NTNH the wavelength order is not the physical one: X-ray arrives with space travel and UV after the first quantum chips. Crystal tiers follow **when each beam becomes available**, not the physics.

---

## 4. Idea 1: Photolithography

### 4.1. The machine

- **Shape:** a box **3 blocks wide, 4 blocks tall and 11 blocks long**. The FEL beam enters only the front end (the end facing the player who placed the machine), through the middle column. Three ports on each long side, one block above the ground: two near the front, one near the back. The FEL beam travels one block above the FEL core, so the lithograph stands on the same ground level as the FEL.
- The machine has a 3D model, made after the concept art from the issue author:
  - a catwalk on top reachable by ladder (like the ZIRNOX);
  - a **polarized window with mirrors** in which you can see the beam being narrowed. The beam takes the colour of the FEL's current wavelength (`EnumWavelengths`);
  - an **operating window** where robots move the wafer around under the beam; the animation stops when the FEL has no power;
  - ports along the bottom of the front panel;
  - a **computer console** on the other side that opens the GUI.
- **GUI:** recipe progress, fluid buffers, a laser animation like the SILEX one, current quality chances in percent, process maturity counter, the layer of the wafer currently in the machine.
- **Built block by block**, like the fusion reactor: place the lithograph core, lay the 3x4x11 casing around it following the hologram (steel blocks, polarized glass, decorative steel) and the core assembles the machine. NEI shows the construction plan; dismantling returns the core and the casing blocks.
- 3D model `lithograph.obj` + `RenderLithograph` (generator: ClankerTools/modeltools). The beam inside takes the FEL crystal colour; plasma glow and the moving wafer stage animate only while processing. A climbable ladder at the back end leads to the roof. Ports (3 per long side) are modelled and show on the placement hologram.
- The beam enters the middle of the end face and **ends inside the machine**, it never comes out.
- **Recipe selection** like the supercomputer: there are three exposure recipes, one per coolant (water, cold PFM, helium-4). The recipe sets the coolant and the tank types; the inserted wafer decides the crystal kind, and every kind runs on every recipe. Duration and power in `hbmLithograph.json` are the values for a logic crystal, the other kinds scale from them. Exposure is 1.5x faster than in the first version.
- **Outputs by quality:** four output slots: perfect (and cursed), normal (intermediate layers and imprecise), damaged, and scrap. An exposure only starts when every possible result, scrap included, has room, so nothing is ever ejected from the machine.
- **Upgrades:** speed, effectiveness, power saving and overdrive (+1 speed per level, consumption x(1 + 10/3 per level), damaged chance +5 points per level).
- **Process maturity:** counts consecutive finished wafers of one kind (up to 32) and cuts the damaged chance by up to 50%; switching kinds halves it.
- The machine block from the creative menu is placed with its near end on the clicked block instead of centred on it. The core hologram stays centred on the core.
- **Slots:** shift-click puts an item only into the slot meant for it, and automation cannot put anything but fluid containers into the container slots.
- **One FEL laser crystal = one crystal kind.** Each kind of silicon crystal needs **its own** FEL laser crystal: exactly that one, not "any crystal at least this strong". So the player builds a separate "FEL + lithograph(s)" line for every crystal kind. One FEL feeds one lithograph.
- **Crafting** the core: beryllium, Desh motors, polarized glass, integrated and analog circuit boards. The GUI is built on the chemical plant texture. The machine opens together with the infrared beam, so its own recipe must not need the crystals it produces.

### 4.2. The production chain

```
Preparation:  substrate ──(assembly machine)──> bare wafer

Layer cycle   wafer + photoresist (chemical plant)                                  -> coated wafer
(repeat N     coated wafer + FEL beam + coolant [LITHOGRAPH]           -> exposed wafer
 times):      exposed wafer + solvent (develop) + etchant (chemical plant)          -> wafer, layer k/N

Finishing:    finished wafer {quality} ──(assembly machine, dicing)──> crystals {kind, quality}
              crystal + polymer plate + gold fine wire ──(assembly machine)──> chip {quality}
```

- **Photoresist** is a new fluid made in the chemical plant from plastic and solvent.
- A wafer remembers how many layers have been done. Harder crystal kinds need **more layers**: more passes, more chemistry, more FEL power, and real logistics, because wafers travel in a loop between the chemical plant and the lithograph. This makes good automation (AE2 or OC) valuable.
- Packaging is the existing assembler chip recipe (polymer + wafer + gold wire), with a crystal in place of the wafer.

### 4.3. Crystal kinds

| Crystal | FEL laser crystal | Beam | Opens at (depth) | Layers (normal / 528) | Etchant | Chip -> used in |
|---|---|---|---|---|---|---|
| Silicon (press) | none | none | Microchip (22) | no lithography | none | CHIP -> BASIC, ADVANCED, OC tier 1 |
| **Logic** | CO2-Desh | Infrared | FEL (24) | 2 / 3 | sulfuric acid | new CHIP_LOGIC -> OC tier 2, **ME Data Bridge**, 1k/4k cells |
| **Bismuth** | Bismuth | Visible | Bismuth (26) | 3 / 4 | nitric acid | CHIP_BISMOID -> Versatile Integrated / Versatile Board, OC tier 3, 16k cells |
| **Quantum** | CMB-Schrabidate | UV | CMB Steel (32) | 4 / 6 | nitric acid | CHIP_QUANTUM -> SSQP, QPU, Quantum Computer, 64k cells |
| **Gallium arsenide** | Iron-Arsenide | X-ray | space, GaAs (30) | 3 / 5 | hydrogen peroxide | GASCHIP; HFCHIP and MOLYCHIP are the same crystal with hafnium / molysite added at packaging; 256k/1024k cells |
| **High-density** | Spark (DNT) | Gamma | Spark (36) | 5 / 8 | hydrogen peroxide | new CHIP_DENSE -> 4096k/16384k cells, best OC parts |
| **Digamma** | Digamma | DRX | 36 | 1 / 1 | radiosolvent | new CHIP_DIGAMMA, easter egg (see 4.8) |

Substrates (bare wafers, assembly machine):

| Kind | Substrate |
|---|---|
| Logic | 1 silicon wafer (press) + peroxide (polishing) |
| Bismuth | 1 silicon wafer + 1 bismuth/arsenic nugget |
| Quantum | 2 silicon wafers + dense BSCCO wire + charged pellet |
| Gallium arsenide | 1 GaAs wafer (press) |
| High-density | 2 silicon wafers + osmiridium nugget |
| Digamma | 2 silicon wafers + dineutronium nugget |

Consequences for progression:

- The quantum crystal needs UV, i.e. CMB steel (Watz mud brick + magnetized tungsten) and an anti-schrabidium cell. **The first quantum chip moves 1-2 steps later** (from depth 31 to about 33), after fusion. This is exactly what sushio4 suggested in the issue.
- Gallium arsenide crystals stay in the space branch, where those chips already are.
- The Crystal Circuit Board is unchanged.

### 4.4. Quality

Three quality levels: **perfect**, **imprecise**, **damaged** (plus **cursed** for digamma, see 4.8). The base chances are roughly 5 / 75 / 20 percent and differ per crystal kind:

| Kind | Base perfect | Base damaged |
|---|---|---|
| Logic | 8% | 15% |
| Bismuth | 5% | 20% |
| Quantum | 3% | 25% |
| Gallium arsenide | 4% | 22% |
| High-density | 2% | 30% |
| Digamma | cursed 70% | 30% |

**The dice are rolled once, on the last exposure.** All other steps are deterministic: they can ruin a wafer only through an infrastructure failure (the FEL lost power or the beam was blocked), never by chance. Rolling on every step would punish the player many times for something they cannot influence.

Quality is stored in the **item metadata**, not NBT, for wafers and crystals, so they stack and work properly in AE2, NEI and autocrafting.

Levers the player controls (none of them are luck):

| Lever | Effect |
|---|---|
| EFFECT upgrade | fewer damaged crystals, slower |
| SPEED upgrade | faster, more power, fewer perfect crystals |
| POWER upgrade | less power |
| **Coolant**, same trade-off as the Supercomputer | water: slow, fewest defects; cold perfluoromethyl: medium; helium-4: fast, more defects. Heated coolant comes out (spent steam / perfluoromethyl) |
| **Process maturity** (yield learning) | the longer the same recipe runs in a row, the fewer defects, up to a cap. Switching recipes lets the bonus decay |
| **Beam stability** | if the FEL loses power or the beam is blocked during an exposure, the whole batch is scrapped |

The GUI always shows the resulting chances in percent.

### 4.5. Yield and defects

| Wafer quality | Crystals after dicing | Their quality |
|---|---|---|
| Perfect | x2 | perfect |
| Imprecise | x1 | imprecise |
| Damaged | x1 | damaged |

(x1 = 4 crystals per wafer for logic, bismuth and gallium arsenide, 2 for quantum, high-density and digamma.)

Defects must never be a dead end. A damaged wafer can be:
- **stripped** of resist in the chemical plant and started again (part of the substrate is lost);
- **diced anyway** into damaged crystals, which make damaged chips;
- **recycled** for what is in it: a bare crystal gives silicon (gallium arsenide for GaAs crystals), a chip also the gold of its bond wires and the polymer of its case.

NTM circuit boards and AE2 cells accept crystals and chips of **imprecise quality or better**. Perfect chips are **required** only by a few endgame recipes: the Crystal Circuit Board (4 perfect quantum chips, 8 in expensive mode) and the 16384k storage components, item and fluid (4 perfect high-density chips each). The Quantum Computer is deliberately left out: a whole stack of them is needed.

### 4.6. Changes to existing recipes

- Press + circuit stamp -> silicon wafer -> CHIP stays. It is the step before lithography for BASIC, ADVANCED and OpenComputers tier 1.
- CHIP_BISMOID, CHIP_QUANTUM and GASCHIP / HFCHIP / MOLYCHIP move to lithography in all modes. The old assembler recipes (`ass.chipBismoid`, `ass.chipQuantum`, `ass.gasChip`, `ass.hfChip`, `ass.molyChip`) and the 528 precision assembler chip recipes are removed.
- OpenComputers tier 2 and 3 processors need logic / bismuth chips (recipes are in NTM's `SolderingRecipes`).

### 4.8. Digamma crystals (easter egg)

- Made with the DRX beam, i.e. an absurd amount of power.
- They are **never perfect**, only "cursed" or damaged.
- An OpenComputers part with a cursed chip has a performance that **fluctuates between 40% and 140% every few seconds, about 90% on average**. A running computer with cursed parts crashes with "memory corrupted" about once every 20 minutes per cursed part and gives a little digamma to everyone within 4 blocks. Cursed chips, crystals and parts are also slightly digamma-hazardous in the inventory.
- Digamma chips fit OC microchips of any tier (tier 2 and 3 have digamma variants), so cursed parts can be built at every tier.
- Accepted **only** by OpenComputers parts. NTM boards, AE2 cells and recipes that need a quality do not take them.
- No practical value, only collector's value. On average they are worse than perfect and even worse than imprecise, so they cannot be abused.

---

## 5. Idea 2: Chip quality drives OpenComputers performance

### 5.1. How quality is carried

- **Perfect chips** are regular chips with an NBT tag, so every recipe that takes chips also takes perfect ones.
- **Imprecise** is the default: chips from the press and every chip that existed before the rework count as imprecise, so nothing breaks.
- **Damaged chips** are a separate item, so no regular recipe accepts them.
- **Cursed** is the quality of digamma chips.
- When an OpenComputers part (CPU, APU, RAM, graphics card, hard drive, microchip) is crafted, the quality of the chips is written into the NBT of the result. Parts and microchips only stack with others of the same quality. The disassembler gives back parts of the same quality. All other parts (cases, screens, other cards, upgrades, servers, ...) carry no quality.

### 5.2. Rules that make quality matter

- **The worst chip decides.** A part's quality is the minimum quality of the chips in its recipe. One damaged chip ruins the whole part, so mixing bad chips into good ones is pointless.
- **Damaged chips only fit CPUs, graphics cards, hard drives, RAM and microchips of tiers 1-2.** Tier 3 parts, APUs and all parts without a quality need imprecise or better: otherwise the disassembler would turn damaged chips into good ones. The rule holds on the crafting table, in the soldering station, the assembly machine, the autocrafter, AE2 and ProjectRed benches.
- **Farming damaged chips is pointless.** A damaged chip costs exactly the same as an imprecise one: same wafer, same beam. Damage is a by-product, never a goal.
- **Perfect pays twice:** a perfect wafer gives twice the crystals, and parts made from perfect chips run at 125%. Only parts with perfect chips can be overclocked.

### 5.3. Numbers

| Quality | Performance | Limits |
|---|---|---|
| Perfect | 125% | can be overclocked: craft a perfect CPU / APU / graphics card / RAM with 2 tantalum capacitors -> 150%, and the computer uses +50% energy per overclocked part |
| Imprecise | 100% | none |
| Damaged | 60% | tier 1-2 parts with a quality only |
| Cursed (DRX) | 40-140%, about 90% on average | see 4.8 |

Why 60% for damaged: the "worst chip" rule and the tier limit already make sure a player is never stuck with damaged parts, so the originally proposed 45% would be needlessly harsh. 70% would be too close to 100% and damaged chips would become the norm. 60% is clearly slower but still playable.

### 5.4. What quality changes

| Part | Affected value |
|---|---|
| CPU / APU | call budget (direct calls per tick) |
| RAM | memory size |
| Graphics card | drawing limits |
| Hard drive | the `speed` parameter, i.e. the cost of `readSector` / `writeSector` |

AE2 components have no quality.

### 5.5. Multiplayer effect

Good processors become a trade good. A player who masters perfect crystals can sell the best graphics cards and processors on a server ("build your own Nvidia and run a monopoly").

---

## 6. AE2 storage cells become more expensive and later

Today every storage component tier is soldered from 3 components of the tier below, and only the 1k base differs (technetium steel for item cells, desh for fluid cells). So 64k is available almost at the same time as 1k, it just costs more. **Each tier gets the crystal of its stage**, which moves the big cells later in progression:

| Component | Today | Added | Available after |
|---|---|---|---|
| 1k | Tc steel / desh | logic crystal (IR) | Tc-99 (26-27) |
| 4k | 3x 1k | logic crystal | Tc-99 |
| 16k | 3x 4k | bismuth crystal (visible) | Bismuth (26) |
| 64k | 3x 16k | quantum crystal (UV) | CMB Steel (32) |
| 256k / 1024k | 3x tier below | gallium arsenide crystal (X-ray) | space |
| 4096k / 16384k | 3x tier below | high-density crystal (gamma) | Spark (36) |
| Extreme cells | | unchanged | endgame |

Fluid cells work the same way (desh base, same crystals). Other AE2 components (processors etc.) **do not change**.

The lazy path (cells) is now stretched over the whole progression, while the programmable path (the bridge) is flexible from the start.

---

## 7. Idea 3: Programmable ME storage (the ME Data Bridge)

### 7.1. The idea

- **The simple way:** AE2 storage cells (section 6).
- **Your own way:** the ME Data Bridge + an OpenComputers computer + an archiver program in Lua. **All the capacity is on OC drives.** If you want huge storage, build a datacenter: drives, RAID, server racks.

The bridge is **only a connector** between the ME network and the computer. It has no capacity of its own: a bridge without a computer stores nothing.

### 7.2. Items are data on drives

- The items of a type are kept as **data blocks** of 1 KB: one block per 64 items (at least one per type). The number is a config option (`21.08_meBridgeItemsPerBlock`).
- Items go in -> the bridge hands the program new blocks (`store`), the program keeps them and confirms (`ack`). Items go out -> the blocks no longer needed are released (`free`), the program deletes them and confirms (`freed`); until then the bridge asks again. A `free` only comes after the next world save, so a crash cannot leave the bridge expecting a deleted block. A block id is never used twice, so a late request cannot hit a newer block.
- **Checks:** every 10 seconds the bridge asks for a random block back (`verify`); the answer must come **within 3 seconds and byte for byte**. Too late or wrong: the type is **frozen**, its items are safe but unavailable until that very block comes back.
- At most 128 blocks wait for their ack; blocks not confirmed within 30 seconds freeze their type. Without a running archiver nothing goes in or comes out.

**The key: a block repeats itself.** The bridge only checks that a block comes back exactly, how the program keeps it is its own business:

| Part of the block | Size | What repeats |
|---|---|---|
| Header and manifest (text: type, block number, item range) | 128 B | deflate shrinks it, a smart program rebuilds it from the block id and keeps nothing |
| Mod part | 128 B | the same for every type of the mod |
| Item part | 192 B | the same for every variant of the item (metadata, NBT) |
| Type part | 320 B | the same in every block of the type, in every bridge |
| Noise | 256 B | unique: the floor no code gets below |

All random parts come from a **secret world key**: they cannot be made up, but each one only has to be kept once. The shared parts are shared between bridges too, so one archive for the whole base saves the most.

### 7.3. What the player sees

- Place the bridge, connect it to the ME network (AE2 cable) and to an OC computer (OC cable).
- Insert the MEArchiver floppy, install and run `me-archiver`. It keeps every block as a file of its own: it works, but it is the worst way.
- Right click with an empty hand shows the bridge's state: types, items, blocks on drives and on their way, whether an archiver runs, frozen types. `getStats()` shows how many bytes the simple archiver would use, the average answer time of checks and failed checks.
- **A bug in the code never deletes items:** lost data makes items unavailable, not gone. Only a player at the bridge can write off the items of lost blocks (sneak + right click with an empty hand, twice). The rest of the type stays frozen until each of its other blocks came back once.
- **If the bridge's own file is damaged**, the bridge goes offline and never overwrites the file: restore it from a backup.
- The bridge's data (types and counts) lives in the save, the block and the item only carry its id. A broken bridge drops with that id and gets its data back when placed; a copied item gets an empty storage.
- Cells and bridges can work in the same network.

### 7.4. What programming gives

**Space** is a ladder players climb on their own (drive space per block of 64 items):

| Archiver | How it keeps blocks | Space |
|---|---|---|
| Floppy | one file per block (OC adds 512 B to every file) | ~1.5 KB |
| Packing | many blocks in one big file with an index | ~1 KB |
| Compression | manifest through the data card's deflate, or rebuilt from the id | ~0.9 KB |
| Shared types | the type part kept once, blocks refer to it | ~0.6 KB |
| Everything shared | mod and item parts once too: a block is its 256 bytes of noise and a reference | ~0.26 KB |

The floppy and the best archiver are **about 6 times** apart on the same drives. So there are two ways to a big storage, more hardware or better code, and neither replaces the other completely.

**Speed.** A check has 3 seconds. Rebuilding a block from parts spread over drives and servers in time takes an index in memory and a cache of the hot parts. Under a big flow of items the unconfirmed blocks hit the limit of 128 and the bridge stops taking items until the program catches up.

**Scale.** A computer holds a few drives. A big base needs servers, RAIDs and a network between them; OC network packets are limited, so blocks travel in pieces. That is the datacenter.

Plus one rule inside the bridge: **limit and void** (`setRule`: "keep at most 100k cobblestone, void the rest"). Programs may only change rules and the priority after a player with build rights on the ME network used a screwdriver on the bridge; a moved bridge is locked again. Logs, graphs and alerts the program does itself through `listTypes`.

### 7.5. Power

- The **bridge** draws power from the ME network like any AE2 device: 2 AE/t plus 1 AE/t per 100k items.
- **Computers and servers** draw OC power through the existing converter.

### 7.6. Balance

An OC tier 3 hard drive (4 MB) holds:

| Archiver | Items per drive | For comparison |
|---|---|---|
| Floppy | ~175,000 | AE2 16k cell: ~130,000 |
| Packing and compression | ~300,000 | |
| Shared types | ~465,000 | 64k cell: ~520,000 |
| Everything shared | ~1 million | 1024k cell: 8.4 million |

A base with 10 million items (16 drives per rack: 4 servers with 4 drives each):

| Archiver | Drives | Racks |
|---|---|---|
| Floppy | ~58 | ~4 |
| Shared types | ~22 | ~1.5 |
| Everything shared | ~10 | less than 1 |

For a lazy player cells are easier. A big base needs a datacenter, a good program, or some of both. The numbers are calculated, not measured in game. `21.08_meBridgeItemsPerBlock` changes the balance; changing it in an existing world makes every bridge store its data again, and the item types stay frozen until their new blocks are on the drives.

### 7.7. Getting started

- A **reference floppy** with a naive archiver (one file per block): simple, but working. With it any player can use the bridge without programming.
- If the community publishes the best archiver, that is fine: the best code does not replace drives, servers and power.

---
## 8. Game modes: normal, expensive, 528

| | Normal | Expensive (`enableExpensiveMode`) | 528 (`enable528`) |
|---|---|---|---|
| Lithography | required | required | required |
| What gets harder | | **materials** | **the process** |
| Lithograph recipes | base | base | base |
| Chemistry per layer | base | 2x photoresist, solvent and etchant (`inputFluidsEx`) | base |
| Layers | base | base | more (see 4.3) |
| **Ion implantation** | no | no | the **cyclotron** (depth 24) is required for bismuth crystals and up. Bombarding the wafer with ions is exactly what doping is. 20 MHE/s is a serious load |
| Base perfect chance | 5% | 5% | 3% |

Expensive mode and 528 **stack**: the first makes materials pricier, the second makes the process longer.

---

## 9. Implementation notes

### 9.1. Where things live in the code

| What | Where |
|---|---|
| Laser wavelengths and FEL crystals | NTM `items/machine/ItemFELCrystal.EnumWavelengths`, `ModItems.laser_crystal_*` |
| FEL beam and its link to SILEX | NTM `tileentity/machine/TileEntityFEL.java` (receiver search). Becomes a generic beam receiver interface so the lithograph can sit on the beam |
| Silicon wafer from the press | NTM `inventory/recipes/PressRecipes.java` |
| Chips in the assembler | NTM `inventory/recipes/AssemblyMachineRecipes.java` |
| Boards from chips; AE2 and OC recipes of NTNH | NTM `inventory/recipes/SolderingRecipes.java` |
| 528 chips with a success chance | NTM `inventory/recipes/PrecAssRecipes.java` |
| Expensive mode and 528 | NTM `config/GeneralConfig` (`enableExpensiveMode`, `enable528`), `GenericRecipe.inputItemsEx` / `inputFluidsEx` |
| Coolants | NTM `inventory/fluid/Fluids.java`: `PERFLUOROMETHYL`, `_COLD`, `_HOT`, `HELIUM4` |
| Supercomputer coolant and broken-output mechanics | NTM `inventory/recipes/SuperComputerRecipes.java` |
| Machine upgrades | NTM `items/machine/ItemMachineUpgrade` (SPEED / EFFECT / POWER), `UpgradeManagerNT` |
| NTM storage in AE2 | NTM `handler/ae2/*` (`MSUExternalStorageHandler` etc.) |
| OC drives | OC `server/component/Drive.scala` (`speed`, `readSector` / `writeSector`) |
| AE2 drivers in OC | OC `integration/appeng/*` |
| AE2 storage API | AE2 `api/storage/ICellHandler`, `ICellProvider`, `IMEInventoryHandler` |

### 9.2. New content (lithography core, already started)

| Content | Class | Notes |
|---|---|---|
| Quality | `com.hbm.util.ChipQuality` | NONE, PERFECT, IMPRECISE, DAMAGED, CURSED; NBT key `ntnhQuality`; "worst chip" helper |
| Crystal kinds, coolants, all chain recipes | `com.hbm.inventory.recipes.LithographyRecipes` | `CrystalKind`, `Coolant`, chemical plant / assembler / precision assembler recipe registration |
| Wafer | `ItemLithoWafer` | meta = ((kind x 16 + layersDone) x 4 + phase) x 5 + quality; phases: clean, coated, exposed, implanted |
| Crystal | `ItemLithoCrystal` | meta = kind x 5 + quality |
| Damaged chip | `ItemCircuitDamaged` | meta = the circuit type it would have been |
| New chips | `ItemCircuit.EnumCircuitType` | CHIP_LOGIC, CHIP_DENSE, CHIP_DIGAMMA, appended to keep metadata stable |
| Photoresist | `Fluids.PHOTORESIST` | appended after the last fluid to keep fluid IDs stable |

Chemical plant and assembler steps are **ordinary recipes** like everywhere else in NTM: one per wafer or crystal, in the recipe JSON files. Steps with the same fluids share an **auto switch group** (coating; etching per etchant; stripping; dicing; packaging, with hafnium and molybdenum chips as groups of their own), so a machine is set up once per fluid and switches by the item it gets. Downgrading a damaged wafer takes only photoresist and is picked by hand. In 528 mode bare bismuth and quantum wafers need the `528.chip_bismoid` / `528.chip_quantum` blueprints. The wafer tooltip names the next step in one or two words.

The digamma branch is a secret: digamma wafers, crystals, chips and every recipe that uses them are hidden from NEI. The recipes still work.

### 9.3. OpenComputers and AE2 integration

- OC and AE2 recipes for NTNH already live in NTM (`SolderingRecipes`), so quality propagation is done at the soldering station output.
- OC internals (CPU call budget, RAM size, HDD speed, graphics card drawing cost, cursed behaviour) are patched with late Mixins that target OC classes by name.
- The bridge is an NTM tile entity implementing the AE2 storage API (AE2 is on NTM's compile classpath) and an OC component (NTM already exposes many machines as OC components).

---

## 10. Implementation phases

| # | Phase | Result |
|---|---|---|
| 0 | Wafers, substrates, photoresist, layer tracking, crystal kinds with quality, NEI | Foundation |
| 1 | Lithograph: multiblock, FEL beam input, layer cycle (chemical plant), dicing, packaging; logic crystal (IR) | MVP for issue #318 |
| 2 | Upgrades, Supercomputer-style coolant, process maturity; bismuth, quantum, gallium arsenide, high-density crystals; chip recipes moved | Full lithography |
| 3 | Expensive mode (materials) and 528 (layers, cyclotron, blueprints for bismuth and quantum wafers) | Modes |
| 4 | Quality in OC: worst chip rule, tier limits, overclocking | Idea 2 |
| 5 | Crystals in AE2 storage components | Section 6 |
| 6 | ME Data Bridge: data blocks on OC drives, store/free/verify, statistics, floppy | MVP of idea 3 |
| 7 | Bridge rules | The main attraction |
| 8 | Sharding and balancing across servers (in the players' programs) | Datacenters |
| 9 | Digamma crystals | Easter egg |
| - | Questbook: lithography, crystals, bridge, new dependencies | Questbook |

---

## 11. Deferred ideas

- **Datacenter cooling:** server racks heat up with load and are cooled with perfluoromethyl (the same coolant as the lithograph). To be done after the main system is finished and balanced.

---

## 12. Design decisions log

Decisions taken while discussing the design, with the reasons:

| Decision | Reason |
|---|---|
| Quality is rolled once, on the last exposure | Rolling on every step punishes the player repeatedly for something they cannot influence |
| Every crystal kind needs its own FEL laser crystal | Forces one lithograph line per chip type, i.e. a real fab, not one machine for everything |
| Crystal tiers follow beam availability, not physics | In NTNH X-ray arrives with space travel and UV after quantum chips |
| The particle accelerator is not used | It opens after the Quantum Processing Unit, too late |
| The cyclotron does ion implantation in 528 | It opens together with the FEL, and ion bombardment is what doping is |
| Coolant works like the Supercomputer's | Players reuse a mechanic they already know |
| "Worst chip decides" instead of averaging | Makes perfect/imprecise chips worth aiming for; averaging would let players farm and mix damaged chips |
| Damaged = 60% and tier 1-2 only | 45% was too harsh, 70% would make damage the norm |
| Perfect chips use NBT, damaged chips are a separate item | Every existing recipe accepts perfect chips automatically and rejects damaged ones automatically |
| Wafer and crystal state in metadata | Stacking, AE2 types, NEI and autocrafting work without special cases |
| No encryption of embedded patterns | It was a riddle for its own sake, solved once and copied by everyone |
| The bridge is only a connector, all capacity is data blocks on OC drives (2026-12-19) | The first version kept the index and a cache in the bridge and only recipe "patterns" on drives: item counts cost nothing, so a few bridges and one small computer held billions of items. Now every 64 items need a 1 KB block on a drive. A block is shared parts (mod, item, type) and 256 bytes of unique noise, so a good archiver fits about 6x more than the floppy (first 1,024 items and 64 bytes, about 20x: four drives were enough for everyone), and checks must be answered within 3 s: big storage needs a datacenter and a good program. Tiers, recipe patterns, the hot cache, quotas, triggers, logs and GPU compute were dropped with it |
| Reliability axis (radiation, RAID) dropped | Extra mechanics that do not add to the programmable storage idea |
| The bridge uses ME network power | Fits the power setup every player already has |
| Bigger AE2 cells need later crystals | Today 64k comes almost together with 1k |
| Everything implemented inside NTM | No forks of OC or AE2 needed; NTM is the mod that ties the pack together |
