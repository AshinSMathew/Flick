-- Install alongside OSRM 6.0.0 /opt/car.lua and /opt/lib.
-- Keep the upstream one-way, vehicle, barrier, access and turn restrictions.
local car = require("car")
local setup_car = car.setup
local process_car = car.process_way

local weights = {
  motorway = 1, trunk = 1, primary = 1, secondary = 0.92,
  tertiary = 0.70, unclassified = 0.56, residential = 0.38,
  living_street = 0.25, road = 0.45
}

car.setup = function()
  local profile = setup_car()
  -- Access tags normally treated as destination-only must never be used.
  profile.restricted_access_tag_list = Set {}
  profile.properties.u_turn_penalty = 90
  return profile
end

car.process_way = function(profile, way, result, relations)
  local highway = way:get_value_by_key("highway")
  if not highway or way:get_value_by_key("route") == "ferry" or way:get_value_by_key("railway") then
    return
  end
  local factor = weights[(highway:gsub("_link$", ""))]
  if not factor then return end
  process_car(profile, way, result, relations)
  -- OSRM routability weight is length / rate. Leave geometry and speeds intact.
  if result.forward_rate > 0 then result.forward_rate = result.forward_rate * factor end
  if result.backward_rate > 0 then result.backward_rate = result.backward_rate * factor end
end

return car
