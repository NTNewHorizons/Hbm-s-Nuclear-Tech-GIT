ME DATA BRIDGE - ARCHIVER GUIDE
===============================

The bridge is an AE2 storage. It keeps the index (item type + count) itself, but an item can only
leave the network while its MATTER PATTERN is in the bridge's small hot cache. Patterns live on your
drives, your program moves them in and out. A bug in your program never deletes items: types whose
pattern is lost stay listed (and safe) until the pattern comes back. Only a player at the bridge can write
lost types off: sneak + right click with an empty hand, twice. Breaking the bridge keeps the whole index
in the dropped block.

REQUESTS (bridge.pull())
  {type="commit", id=..., data=...}   a new type entered the network: store data, then bridge.ack(id)
                                      (uncommitted patterns block the cache, so ack quickly)
  {type="fetch", id=...}              someone wants a type whose pattern is cold: bridge.supply(id, data)
  {type="trigger", id=..., count=...} a trigger you set fired
  nil                                 nothing to do

SIGNALS (for every computer that called pull() or setTrigger())
  me_request(kind, id)                a commit or fetch request was queued: no need to poll
  me_trigger(id, count)               a trigger fired (it is also queued for pull())

API
  pull()                    next request or nil
  ack(id)                   the pattern of a commit is stored
  supply(id, data)          hand a pattern back (fetch answer, or prefetch any time). Returns true, or false
                            plus a reason: wrong_data (type marked lost), cache_full / not_ready (try later)
  reportLost(id)            you cannot find a pattern: the type stays listed but unavailable until supply()
  isResident(id)            is the pattern in the hot cache?
  listTypes()               {id, label, count, committed, resident, size, lost} for every type
  getStats()                types, items, cache use, hit rate, average fetch latency, bytesPerType,
                            opsPerSecond, lostTypes, ...
  setRule(id, {max=, void=, quota=, players={name=quota}})   limits, voiding, hourly take limits
  getRules(), setTrigger(id, below), getLog(n), priority([n])

LEASES
  A pulled commit or fetch that is not answered within 30 seconds is handed out again,
  so a crashed archiver loses nothing. Restarting it is enough.

PATTERN FORMAT
  pattern = "NTP1" varint(headerLength) header u8(childCount) child*
  child   = 0x00 varint(length) pattern      an ingredient's pattern, embedded as is
          | 0x01 sha256(pattern) (32 bytes)  a reference (deep recipes, very large patterns)
  varint  = 7 bits per byte, low bits first, high bit set when more bytes follow

  Raw materials have random headers generated from this world's secret key: you cannot make them up,
  you can only keep them. Crafted items embed the patterns of their ingredients, byte for byte the same
  wherever they appear. Steel shows up inside hundreds of patterns...

WHERE TO GO FROM HERE
  space  - store every distinct embedded pattern once and rebuild the rest from references
  speed  - keep hot patterns in RAM, prefetch what autocrafting is about to need (the AE2 driver lists
           crafting jobs), answer fetches before anyone notices
  scale  - one computer is not enough for a big base: spread patterns over several servers and drives,
           pass them over the network in pieces (OC network packets are limited in size)
  The bridge statistics tell you whether a change helped.

GRAPHICS CARDS
  A graphics card is also a compute device. Its throughput depends on its tier and chip quality:
  gpu.hash(data | {data...}), gpu.findDuplicates({blocks...}), gpu.compare(a, b), gpu.computeBudget()
