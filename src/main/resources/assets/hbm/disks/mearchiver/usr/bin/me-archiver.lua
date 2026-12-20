-- me-archiver: the naive reference archiver for the NTM ME Data Bridge.
-- Stores every matter pattern as one file, no compression, no cache, no prefetch.
-- It works, but it wastes disk space and keeps autocrafting waiting. Writing a better one is the point.
--
-- usage: me-archiver [directory]       (default: /home/me-archive)
-- Read /usr/share/me-archiver/README.txt for the pattern format and the full bridge API.

local component = require("component")
local filesystem = require("filesystem")
local event = require("event")
local shell = require("shell")

if not component.isAvailable("ntm_me_bridge") then
  io.stderr:write("No ME Data Bridge connected (component ntm_me_bridge).\n")
  return
end

local bridge = component.ntm_me_bridge
local args = shell.parse(...)
local dir = args[1] or "/home/me-archive"
filesystem.makeDirectory(dir)

local function path(id)
  return filesystem.concat(dir, (id:gsub("[^%w%-_%.@#]", "_")) .. ".ntp")
end

local function load(id)
  local file = io.open(path(id), "rb")
  if not file then return nil end
  local data = file:read("*a")
  file:close()
  return data
end

-- write to a temporary file, read it back, then move it into place: a full disk never leaves a
-- truncated pattern behind that was already acknowledged
local function store(id, data)
  local final = path(id)
  local temp = final .. ".tmp"
  local file, reason = io.open(temp, "wb")
  if not file then return false, reason end
  local ok, err = file:write(data)
  file:close()
  if not ok then filesystem.remove(temp) return false, err end
  local check = io.open(temp, "rb")
  local written = check and check:read("*a")
  if check then check:close() end
  if written ~= data then filesystem.remove(temp) return false, "verification failed (disk full?)" end
  filesystem.remove(final)
  if not filesystem.rename(temp, final) then return false, "rename failed" end
  return true
end

print("me-archiver: storing patterns in " .. dir .. " (Ctrl+C to stop)")
local stored, served, missing = 0, 0, 0

while true do
  local request = bridge.pull()
  if request then
    if request.type == "commit" then
      local ok, reason = store(request.id, request.data)
      if ok then
        bridge.ack(request.id)
        stored = stored + 1
      else
        -- not acknowledged: the bridge hands the commit out again after its lease runs out
        io.stderr:write("cannot store " .. request.id .. ": " .. tostring(reason) .. "\n")
        os.sleep(1)
      end
    elseif request.type == "fetch" then
      local data = load(request.id)
      if data then
        local ok, reason = bridge.supply(request.id, data)
        if ok then
          served = served + 1
        elseif reason == "cache_full" or reason == "not_ready" then
          os.sleep(0.5) -- temporary: the fetch comes back after the lease, the data is fine
        else
          missing = missing + 1 -- wrong_data: the bridge already marked the type lost
          io.stderr:write("pattern corrupted: " .. request.id .. "\n")
        end
      else
        missing = missing + 1
        bridge.reportLost(request.id) -- the items stay safe, the type is marked lost until the pattern comes back
        io.stderr:write("pattern missing: " .. request.id .. "\n")
      end
    elseif request.type == "trigger" then
      print(string.format("trigger: %s dropped to %d", request.id, request.count))
    end
  else
    -- sleep until the bridge signals new work (or Ctrl+C); the timeout is only a safety net
    local name = event.pullMultiple(5, "me_request", "interrupted")
    if name == "interrupted" then break end
  end
end

print(string.format("stopped: %d stored, %d served, %d missing", stored, served, missing))
