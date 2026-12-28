#!/bin/sh
set -eu
cd "$(dirname "$0")"
image=ghcr.io/project-osrm/osrm-backend:v6.0.0
test -s roads.osm.pbf
run() {
    docker run --rm -v "$PWD:/data" -v "$PWD/flick.lua:/opt/flick.lua:ro" "$image" "$@"
}
run osrm-extract -p /opt/flick.lua /data/roads.osm.pbf
run osrm-partition /data/roads.osrm
run osrm-customize /data/roads.osrm
docker run --rm -p 127.0.0.1:5000:5000 -v "$PWD:/data:ro" "$image" osrm-routed --algorithm mld /data/roads.osrm
