#!/usr/bin/env python3
"""
Builds the world-map assets the app ships.

Input  (downloaded once, not committed):
    world-atlas@2  https://registry.npmjs.org/world-atlas/-/world-atlas-2.0.2.tgz
    → land-110m.json      Natural Earth 1:110m land polygons, as TopoJSON
    → countries-110m.json the same, per country, used only for centroids

Output (committed, both under app/src/main/assets/):
    world_map.bin         every coastline as a pen-up polyline of int16 lon/lat,
                          degrees x 100 — ~20 KB for the whole planet
    country_centers.tsv   ISO-3166 alpha-2 -> "lat,lon" of the country's
                          largest polygon, so a marker can be placed for a
                          country an IP lookup only named

Why coastlines and not filled polygons: a filled ring that crosses the
antimeridian (Russia, Fiji, Antarctica) has to be clipped against the map edge
and re-closed, and every approximation of that shows up as a smear across the
Pacific. Stroking an unwrapped polyline instead means the part past ±180° simply
falls outside the canvas. The app draws these as a thin outline over a dark
canvas, which is both the safer geometry and the look the design wants.

Usage:  python3 tools/build-world-map.py /path/to/extracted/world-atlas
License: Natural Earth is public domain; world-atlas is ISC. Neither is modified
in substance — this only re-encodes the coordinates.
"""
import json
import pathlib
import struct
import sys

import pycountry

SCALE = 100          # degrees -> int16 units (1/100 deg ≈ 1.1 km)
MAGIC = b"RNMAP1"


def load_topo(path):
    with open(path, encoding="utf-8") as handle:
        return json.load(handle)


def decode_arcs(topo):
    scale = topo["transform"]["scale"]
    translate = topo["transform"]["translate"]
    arcs = []
    for arc in topo["arcs"]:
        x = y = 0
        points = []
        for dx, dy in arc:
            x += dx
            y += dy
            points.append((x * scale[0] + translate[0], y * scale[1] + translate[1]))
        arcs.append(points)
    return arcs


def ring_points(arcs, ring):
    points = []
    for index in ring:
        arc = arcs[index] if index >= 0 else list(reversed(arcs[~index]))
        if points and points[-1] == arc[0]:
            arc = arc[1:]
        points.extend(arc)
    return points


def split_at_seam(points):
    """
    Break a ring where it jumps across the antimeridian.

    Longitudes are never shifted: TopoJSON stores real -180..180 values, and a
    ring for Russia (or Fiji, or Antarctica) contains one segment that leaves
    the right edge and reappears on the left. Joining those two points draws a
    line across the whole Pacific. Dropping the join and starting a new stroke
    leaves the coastline correct at 110m — the seam itself is open ocean on this
    projection, so nothing is lost visually.
    """
    segments = []
    current = []
    previous = None
    for lon, lat in points:
        if previous is not None and abs(lon - previous) > 180:
            if len(current) > 1:
                segments.append(current)
            current = []
        current.append((lon, lat))
        previous = lon
    if len(current) > 1:
        segments.append(current)
    return segments


def polygons(topo, arcs, name):
    geometry = topo["objects"][name]["geometries"]
    for feature in geometry:
        kind = feature["type"]
        if kind == "Polygon":
            yield feature["arcs"]
        elif kind == "MultiPolygon":
            for polygon in feature["arcs"]:
                yield polygon


def build_land(topo_file):
    topo = load_topo(topo_file)
    arcs = decode_arcs(topo)
    polylines = []
    for polygon in polygons(topo, arcs, "land"):
        for ring in polygon:
            for segment in split_at_seam(ring_points(arcs, ring)):
                if len(segment) > 2:
                    polylines.append(segment)
    return polylines


def quantize(points):
    out = []
    for lon, lat in points:
        out.append(max(-32768, min(32767, int(round(lon * SCALE)))))
        out.append(max(-32768, min(32767, int(round(lat * SCALE)))))
    return out


def write_binary(polylines, target):
    blob = bytearray(MAGIC)
    blob += struct.pack("<HH", len(polylines), SCALE)
    for points in polylines:
        blob += struct.pack("<H", len(points))
        blob += struct.pack(f"<{len(points) * 2}h", *quantize(points))
    target.write_bytes(blob)
    return len(blob)


def ring_area_centroid(points):
    area = 0.0
    cx = 0.0
    cy = 0.0
    count = len(points)
    for index in range(count):
        x0, y0 = points[index]
        x1, y1 = points[(index + 1) % count]
        cross = x0 * y1 - x1 * y0
        area += cross
        cx += (x0 + x1) * cross
        cy += (y0 + y1) * cross
    if area == 0:
        return 0.0, None
    area *= 0.5
    return abs(area), (cx / (6.0 * area), cy / (6.0 * area))


def build_centers(topo_file):
    topo = load_topo(topo_file)
    arcs = decode_arcs(topo)
    rows = {}
    for feature in topo["objects"]["countries"]["geometries"]:
        numeric = str(feature.get("id", "")).zfill(3)
        try:
            country = pycountry.countries.get(numeric=numeric)
        except LookupError:
            country = None
        if country is None or not getattr(country, "alpha_2", None):
            continue
        best = (0.0, None)
        rings = [feature["arcs"]] if feature["type"] == "Polygon" else feature["arcs"]
        for polygon in rings:
            for ring in polygon:
                points = ring_points(arcs, ring)
                if len(points) < 3:
                    continue
                area, centroid = ring_area_centroid(points)
                if centroid is not None and area > best[0]:
                    best = (area, centroid)
        if best[1] is None:
            continue
        lon, lat = best[1]
        rows[country.alpha_2.upper()] = (lat, lon)
    return rows


def main():
    if len(sys.argv) != 2:
        print(__doc__)
        return 1
    source = pathlib.Path(sys.argv[1])
    root = pathlib.Path(__file__).resolve().parents[1]
    assets = root / "app/src/main/assets"
    assets.mkdir(parents=True, exist_ok=True)

    polylines = build_land(source / "land-110m.json")
    size = write_binary(polylines, assets / "world_map.bin")
    points = sum(len(line) for line in polylines)
    print(f"world_map.bin: {len(polylines)} polylines, {points} points, {size / 1024:.1f} KB")

    centers = build_centers(source / "countries-110m.json")
    lines = ["# ISO-3166 alpha-2 \t latitude \t longitude",
             "# generated by tools/build-world-map.py from Natural Earth 110m"]
    for code in sorted(centers):
        lat, lon = centers[code]
        lines.append(f"{code}\t{lat:.3f}\t{lon:.3f}")
    (assets / "country_centers.tsv").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"country_centers.tsv: {len(centers)} countries")
    return 0


if __name__ == "__main__":
    sys.exit(main())
