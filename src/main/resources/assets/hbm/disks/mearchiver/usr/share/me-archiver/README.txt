ME DATA BRIDGE - ARCHIVER GUIDE
===============================

The bridge connects an AE2 network to this computer. It stores nothing itself: the items are DATA BLOCKS that
your program keeps on the computer's drives. One block is 1 KB and stands for 64 items of one type (the server can
change that number: getStats().itemsPerBlock). Every type needs at least one block. How many items fit depends on your drives AND on how well your program keeps the
blocks. This simple archiver keeps every block as a file of its own, which is the worst way to do it.

The bridge only checks one thing: when it asks for a block, the bytes must come back exactly. How you keep them
is up to you.

BLOCK LAYOUT (1024 bytes)
  offset  size
     0      4   "NTB2"
     4    124   manifest, text: "type=<type id>;block=<n>;items=<first>-<last>;" padded with "."
   128    128   mod part    - the same in every block of every type of that mod (all "hbm:..." types)
   256    192   item part   - the same for every metadata/NBT variant of the item ("hbm:ingot_steel")
   448    320   type part   - the same in every block of the type, in every bridge
   768    256   noise       - unique to this bridge, type and block: no code gets below this

  A block id is "<type id>/<n>.<allocation>" (old blocks have no ".<allocation>"), the type id is
  "<mod>:<item>@<meta>[#<nbt hash>]". Ids are never used twice: when block n is needed again it gets a new id.
  The random parts are made from this world's secret key: you cannot make them up, but you only have to keep each of them once.

HOW IT GOES
  items go in   -> {type="store", id=..., data=...}  write the data to a drive, then bridge.ack(id)
                                                    (false: no longer needed, delete it)
  items go out  -> {type="free", id=...}             the block is no longer needed, delete it, then
                                                    bridge.freed(id)
                                                    (comes after the next world save, usually within a minute)
  now and then  -> {type="verify", id=...}           read the block back and bridge.supply(id, data)

  A check must be answered within 3 seconds. If it gets no answer in time or a wrong one, that item type is
  FROZEN: its items stay safe and listed, but cannot be taken out until that very block comes back. At most 128
  blocks may wait for their ack; blocks not confirmed within 30 seconds freeze their type too. New items are only
  taken, and items only come out, while an archiver runs (calls pull() at least every 10 seconds).

  A bug in your program never deletes items. A player at the bridge can write off the items of lost blocks: sneak +
  right click with an empty hand, twice. The bridge then asks for every other block of that type, which stays frozen
  until all of them came back. A plain right click shows what the bridge is doing.

API (component ntm_me_bridge)
  pull()                    next request (see above) or nil. A computer that calls pull() also gets the
                            signal me_request when there is new work after a nil: no need to poll, but
                            call pull() until it returns nil.
  ack(id)                   the block of a store request you got from pull() is on a drive: true, or false if it is no longer needed
  freed(id)                 the block of a free request is deleted
  supply(id, data)          hands a block back (answer to verify): true, or false if it is wrong
  getId()                   the bridge's id: stays the same when it is moved, a good folder name
  listTypes([offset, limit]) a page (default the first 256) of {id, label, count, blocks, pending, frozen},
                            and the total number of types
  getStats()                types, items, blocks, pendingBlocks, frozenTypes, verified, failedChecks, ...
  setRule(id, {max=, void=}) keep at most max items of a type, void the rest if void is true
                            (up to 1024 rules)
  getRules(), priority([n])
                            setRule and priority(n) only work after a player with build rights on the ME network
                            used a screwdriver on the bridge (again to lock it), else nil and the reason.
                            A secured network that player may not build on locks the bridge again and
                            clears its rules and priority

  The server changing the number of items per block makes the bridge hand out every block again. A type stays
  frozen until all its new blocks are confirmed.

  Requests that get no answer are handed out again after 10 seconds, so a crashed archiver loses nothing.
  Restarting it is enough.

WHERE TO GO FROM HERE (drive space per block)
  this program   one file per block: 1 KB + 512 bytes that OC adds to every file           ~1.5 KB
  pack           many blocks in one big file with an index                                  ~1 KB
  compress       the manifest is text: the data card's deflate() shrinks it, or rebuild it
                 from the block id and keep nothing at all                                  ~0.9 KB
  share          keep every type part once, and the block only as a reference to it          ~0.6 KB
  share it all   item and mod parts once too: a block is its 256 bytes of noise + a reference ~0.26 KB
  The shared parts are shared between bridges as well: one archive for the whole base saves the most.

  speed  - a check has 3 seconds. Rebuilding a block from parts spread over many drives and servers needs an
           index in memory and the hot parts cached. Under a big flow of items new blocks pile up (128 at most)
           and the bridge stops taking items until your program catches up.
  scale  - a computer holds only a few drives: a big base needs servers, RAIDs and a network between them
           (OC network packets are limited in size, so blocks travel in pieces).
  getStats() shows bytes (what this program would keep), the average answer time and failed checks: compare
  bytes with what your drives really use to see how good your archiver is.
