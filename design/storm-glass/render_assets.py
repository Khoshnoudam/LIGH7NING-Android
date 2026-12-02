"""Generate Android WebP resources from the checked-in Storm Glass flags."""

from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import tempfile

KIT = Path(__file__).resolve().parent
RES = KIT.parents[1] / 'V2rayNG/app/src/main/res'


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
    flag_files = sorted((KIT / 'flags/finished').glob('*.svg'))
    if len(flag_files) != 54:
        raise SystemExit('Run flags/build_flags.py first.')
    with ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(raster, flag_files))
