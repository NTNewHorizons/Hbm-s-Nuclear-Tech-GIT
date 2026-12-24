-- me-archiver: the simple reference archiver for the NTM ME Data Bridge.
-- Keeps every data block as one file. It works, but every file costs extra drive space:
-- packing blocks into bigger files, spreading them over servers and answering faster is the point of writing your own.
--
-- usage: me-archiver [directory]       (default: /home/me-archive/<bridge id>)
-- Read /usr/share/me-archiver/README.txt for how the bridge works and its full API.

local component = require("component")
local computer = require("computer")
local filesystem = require("filesystem")
local event = require("event")
local shell = require("shell")

if not component.isAvailable("ntm_me_bridge") then
  io.stderr:write("No ME Data Bridge connected (component ntm_me_bridge).\n")
  return
end

local bridge = component.ntm_me_bridge
local args = shell.parse(...)
-- one folder per bridge: its id stays the same when the bridge is moved
local id, stats = bridge.getId(), bridge.getStats()
if not id or not stats then
  io.stderr:write("The ME Data Bridge does not answer.\n")
  return
end
local dir = args[1] and shell.resolve(args[1]) or filesystem.concat("/home/me-archive", id)
if not filesystem.isDirectory(dir) and stats.blocks > 0 then
  io.stderr:write("The bridge has stored blocks, but there is no archive in " .. dir .. ".\n")
  io.stderr:write("Put its drive back in. If the data is gone for good, create the directory and start again.\n")
  return
end
if not filesystem.isDirectory(dir) then
  local ok, reason = filesystem.makeDirectory(dir)
  if not ok then
    io.stderr:write("Cannot create " .. dir .. ": " .. tostring(reason or "is the drive read-only?") .. "\n")
    return
  end
end

-- blocks are written here first; one file per computer, so archivers sharing the directory do not collide
local temp = filesystem.concat(dir, "tmp-" .. computer.address())
local fs = filesystem.get(temp)
if not fs then
  io.stderr:write("There is no drive at " .. dir .. ".\n")
  return
end
local drive = fs.address

-- a missing file only means "deleted" while the drive it was on is still there
local function driveAvailable()
  local fs = filesystem.get(temp)
  return fs ~= nil and fs.address == drive and filesystem.isDirectory(dir)
end

-- file name of a block id: small letters, digits and -_.@ stay, everything else becomes %XX, so two ids never share a
-- file (capital letters too: a server on Windows does not tell them apart)
local function path(id)
  local name = id:gsub("[^%l%d%-_%.@]", function(c) return string.format("%%%02X", c:byte()) end)
  return filesystem.concat(dir, name .. ".blk")
end

local function readFile(p)
  local file = io.open(p, "rb")
  if not file then return nil end
  local data = file:read("*a")
  file:close()
  return data
end

-- write, read back, then confirm: a full drive never confirms a block that is not really there
-- the finished file replaces the old one in one step, a stored block is never left half written
local function store(id, data)
  local p = path(id)
  if readFile(p) == data then return true end
  local file, reason = io.open(temp, "wb")
  if not file then return false, reason end
  local ok, err = file:write(data)
  file:close()
  if ok and readFile(temp) == data then
    ok, err = filesystem.rename(temp, p)
    if ok then return true end
  end
  filesystem.remove(temp)
  return false, err or "verification failed (drive full?)"
end

print("me-archiver: keeping data blocks in " .. dir .. " (Ctrl+C to stop)")
local stored, freed, checked = 0, 0, 0

while true do
  local request = bridge.pull()
  if request then
    if request.type == "store" then
      local ok, reason = store(request.id, request.data)
      if ok then
        if bridge.ack(request.id) then
          stored = stored + 1
        else
          -- the items left meanwhile; an id is never used twice, so this cannot hit another block
          filesystem.remove(path(request.id))
        end
      else
        -- not confirmed: the bridge hands the block out again after 10 seconds
        io.stderr:write("cannot store " .. request.id .. ": " .. tostring(reason) .. "\n")
        os.sleep(1)
      end
    elseif request.type == "free" then
      local p = path(request.id)
      if filesystem.exists(p) then filesystem.remove(p) end
      if filesystem.exists(p) or not driveAvailable() then
        -- not confirmed: the bridge asks again after 10 seconds
        io.stderr:write("cannot delete " .. request.id .. "\n")
      elseif bridge.freed(request.id) then
        freed = freed + 1
      end
    elseif request.type == "verify" then
      local data = readFile(path(request.id))
      if data and bridge.supply(request.id, data) then
        checked = checked + 1
      else
        -- the type stays frozen (items safe, not available) until the block comes back
        io.stderr:write("block missing or damaged: " .. request.id .. "\n")
      end
    end
  else
    -- sleep until the bridge signals new work (or Ctrl+C); the timeout keeps the bridge seeing a running archiver
    local name = event.pullMultiple(5, "me_request", "interrupted")
    if name == "interrupted" then break end
  end
end

print(string.format("stopped: %d stored, %d freed, %d checks passed", stored, freed, checked))
