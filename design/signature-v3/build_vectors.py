"""Convert the Signature V3 masters and install the supplied Android files."""
from argparse import ArgumentParser
from pathlib import Path
from xml.etree import ElementTree as ET

PACK = Path(__file__).resolve().parent
RES = PACK.parents[1] / "V2rayNG/app/src/main/res"
ANDROID = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ANDROID)


def android(**attributes):
    return {f"{{{ANDROID}}}{key}": str(value) for key, value in attributes.items()}


def path_data(node):
    tag = node.tag.split("}")[-1]
    if tag == "path":
        return node.attrib["d"]
    if tag == "circle":
        x, y, radius = (float(node.attrib[k]) for k in ("cx", "cy", "r"))
        return f"M{x-radius:g},{y:g} a{radius:g},{radius:g} 0 1,0 {2*radius:g},0 a{radius:g},{radius:g} 0 1,0 {-2*radius:g},0 Z"
    if tag == "rect":
        x, y, width, height = (float(node.attrib.get(k, 0)) for k in ("x", "y", "width", "height"))
        rx = min(float(node.get("rx", node.get("ry", 0))), width / 2)
        ry = min(float(node.get("ry", node.get("rx", 0))), height / 2)
        right, bottom = x + width, y + height
        if not rx or not ry:
            return f"M{x:g},{y:g} H{right:g} V{bottom:g} H{x:g} Z"
        arc = f"A{rx:g},{ry:g} 0 0,1"
        return (f"M{x+rx:g},{y:g} H{right-rx:g} {arc} {right:g},{y+ry:g}"
                f" V{bottom-ry:g} {arc} {right-rx:g},{bottom:g}"
                f" H{x+rx:g} {arc} {x:g},{bottom-ry:g}"
                f" V{y+ry:g} {arc} {x+rx:g},{y:g} Z")
    raise ValueError(f"Unsupported shape {tag}")


def convert(source):
    root = ET.parse(source).getroot()
    left, top, width, height = map(int, root.attrib["viewBox"].split())
    assert (left, top) == (0, 0) and width == height
    vector = ET.Element("vector", android(width="24dp", height="24dp", viewportWidth=width, viewportHeight=height))
    if source.stem in {"chevron_left", "chevron_right"}:
        vector.attrib.update(android(autoMirrored="true"))

    def visit(node, inherited):
        assert not {"transform", "style", "id"} & node.attrib.keys(), source
        paint = inherited | node.attrib
        if node.tag.split("}")[-1] in {"svg", "g"}:
            for child in node:
                visit(child, paint)
            return
        attrs = {"pathData": path_data(node)}
        for prop, channel in (("fill", "fill"), ("stroke", "stroke")):
            color = paint.get(prop, "#000000" if prop == "fill" else "none")
            if color == "none":
                continue
            assert color.startswith("#"), (source, color)
            attrs[channel + "Color"] = color
            if paint.get("opacity", "1") != "1":
                attrs[channel + "Alpha"] = paint["opacity"]
            if prop == "stroke":
                attrs.update(strokeWidth=paint["stroke-width"], strokeLineCap=paint["stroke-linecap"],
                             strokeLineJoin=paint["stroke-linejoin"])
        ET.SubElement(vector, "path", android(**attrs))

    visit(root, {})
    ET.indent(vector)
    return b'<?xml version="1.0" encoding="utf-8"?>\n' + ET.tostring(vector, encoding="utf-8") + b"\n"


def resources(notification_source):
    for state in ("default", "active", "status"):
        for source in sorted((PACK / "icons" / state).glob("*.svg")):
            suffix = "_active" if state == "active" else ""
            yield RES / "drawable" / f"signature_{source.stem}{suffix}.xml", convert(source)
    for source in sorted((PACK / "brand").glob("mark_*.svg")):
        yield RES / "drawable" / f"signature_{source.stem}.xml", convert(source)
    android_resources = PACK / "android/res"
    for source in sorted(android_resources.glob("*/*")):
        relative_path = source.relative_to(android_resources)
        if notification_source and relative_path == Path("drawable/ic_stat_ligh7ning.xml"):
            source = notification_source
        yield RES / relative_path, source.read_bytes()


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--notification-source", type=Path,
                        help="Android XML for a newer notification mark, if supplied")
    args = parser.parse_args()
    failures = []
    for path, data in resources(args.notification_source):
        if args.check:
            if not path.exists() or path.read_bytes() != data:
                failures.append(path.name)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    if failures:
        parser.exit(1, "Regenerate: " + ", ".join(failures) + "\n")


if __name__ == "__main__":
    main()
