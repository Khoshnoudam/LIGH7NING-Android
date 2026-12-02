"""Generate Android resources from the checked-in Storm Glass vector masters."""

from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

KIT = Path(__file__).resolve().parent
RES = KIT.parents[1] / 'V2rayNG/app/src/main/res'
ANDROID = 'http://schemas.android.com/apk/res/android'
ET.register_namespace('android', ANDROID)


def android(**attrs):
    return {f'{{{ANDROID}}}{key}': str(value) for key, value in attrs.items()}


def svg_path(element):
    shape = element.tag.rsplit('}', 1)[-1]
    if shape == 'path':
        return element.attrib['d']
    if shape in ('circle', 'ellipse'):
        x, y = (float(element.attrib[k]) for k in ('cx', 'cy'))
        rx = float(element.get('rx') or element.attrib['r'])
        ry = float(element.get('ry') or element.attrib['r'])
        return f'M{x-rx},{y} a{rx},{ry} 0 1,0 {2*rx},0 a{rx},{ry} 0 1,0 {-2*rx},0 z'
    if shape == 'rect':
        x, y, w, h = (float(element.attrib[k]) for k in ('x', 'y', 'width', 'height'))
        radius = float(element.get('rx', '0'))
        return (
            f'M{x+radius},{y} H{x+w-radius} Q{x+w},{y} {x+w},{y+radius}'
            f' V{y+h-radius} Q{x+w},{y+h} {x+w-radius},{y+h}'
            f' H{x+radius} Q{x},{y+h} {x},{y+h-radius}'
            f' V{y+radius} Q{x},{y} {x+radius},{y} Z'
        )
    raise ValueError(f'Unsupported icon shape {shape!r}')


def vector(svg, name=None, replacement=None):
    original = ET.parse(svg).getroot()
    assert original.attrib['viewBox'] == '0 0 24 24'
    result = ET.Element('vector', android(width='24dp', height='24dp', viewportWidth=24, viewportHeight=24))
    if svg.stem in ('ic_back', 'ic_forward'):
        result.attrib.update(android(autoMirrored='true'))

    def paths(element, inherited):
        assert 'transform' not in element.attrib
        tag = element.tag.rsplit('}', 1)[-1]
        if tag == 'defs':
            assert not list(element), f'{svg.name} has paint definitions'
            return
        attrs = inherited | element.attrib
        if tag in ('svg', 'g'):
            for child in element:
                paths(child, attrs)
            return
        current_color = attrs.get('color', '#000000')
        fill = attrs.get('fill', '#000000')
        if fill == 'currentColor':
            fill = current_color
        if replacement and fill == replacement[0]:
            fill = replacement[1]
        settings = {'pathData': svg_path(element)}
        if fill != 'none':
            settings['fillColor'] = fill
        stroke = attrs.get('stroke', 'none')
        if stroke == 'currentColor':
            stroke = current_color
        if stroke != 'none':
            settings |= dict(
                strokeColor=stroke, strokeWidth=attrs['stroke-width'],
                strokeLineCap=attrs.get('stroke-linecap', 'butt'),
                strokeLineJoin=attrs.get('stroke-linejoin', 'miter'),
            )
        ET.SubElement(result, 'path', android(**settings))

    paths(original, {})
    ET.indent(result)
    destination = RES / 'drawable' / f'storm_{name or svg.stem}.xml'
    ET.ElementTree(result).write(destination, encoding='utf-8', xml_declaration=True)


def raster(svg):
    name = svg.stem
    with tempfile.TemporaryDirectory() as work:
        png = Path(work) / 'asset.png'
        subprocess.run(
            ['inkscape', str(svg), '--export-width=384', f'--export-filename={png}'],
            stdout=subprocess.DEVNULL, check=True,
        )
        subprocess.run([
            'magick', str(png), '-define', 'webp:lossless=true',
            str(RES / 'drawable-nodpi' / f'storm_{name}.webp'),
        ], check=True)


if __name__ == '__main__':
    for source in sorted((KIT / 'icons').glob('*.svg')):
        vector(source)
    vector(KIT / 'icons/ping_red_2.svg', 'ping_orange_2', ('#FF4545', '#FFA726'))
    flag_files = sorted((KIT / 'flags/finished').glob('*.svg'))
    if len(flag_files) != 54:
        raise SystemExit('Run flags/build_flags.py first.')
    sources = sorted((KIT / 'branding').glob('*.svg')) + flag_files
    with ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(raster, sources))
