"""Run from a network-enabled development environment with Python 3.
Downloads circular flag SVGs and combines them with local glass overlays.
Review upstream license and artwork before shipping.
"""
from pathlib import Path
from urllib.request import urlopen
import xml.etree.ElementTree as ET
import re
root=Path(__file__).resolve().parent
codes='au at be br ca cz dk fi fr de in id ie it jp lt nl no pl ro rs sg es se ch gb us'.split()
base='https://raw.githubusercontent.com/HatScripts/circle-flags/0f94d537e974943ed747e05f9f2c97b4320f85b4/'
ns='http://www.w3.org/2000/svg'
ET.register_namespace('',ns)
(root/'source').mkdir(exist_ok=True)
(root/'finished').mkdir(exist_ok=True)
for code in codes:
    raw=urlopen(base+'flags/'+code+'.svg',timeout=30).read()
    (root/'source'/f'{code}.svg').write_bytes(raw)
    art=ET.fromstring(raw)
    # Prefix source ids so they cannot collide with overlay definitions.
    rawtext=raw.decode()
    ids=re.findall(r'\bid=[\"\']([^\"\']+)[\"\']',rawtext)
    for id_ in ids:
        rawtext=re.sub(r'(id=[\"\'])'+re.escape(id_)+r'([\"\'])',r'\g<1>flag_'+id_+r'\2',rawtext)
        rawtext=rawtext.replace('url(#'+id_+')','url(#flag_'+id_+')').replace('href="#'+id_+'"','href="#flag_'+id_+'"')
    for state in ('default','selected'):
        overlay=ET.parse(root/f'glass_overlay_{state}.svg').getroot()
        art=ET.fromstring(rawtext)
        for k,v in dict(x='10',y='10',width='108',height='108',preserveAspectRatio='xMidYMid meet').items(): art.set(k,v)
        overlay.insert(0,art)
        ET.ElementTree(overlay).write(root/'finished'/f'flag_{code}_{state}.svg',encoding='utf-8',xml_declaration=True)
print('Created 54 flag SVGs. Review all artwork and upstream license before release.')
