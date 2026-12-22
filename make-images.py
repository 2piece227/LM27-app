#!/usr/bin/env python3
"""images/icon.* 한 장으로 앱 아이콘 15장 · 시작 화면 11장을 만든다 (Pillow 필요). images/splash.*가 있으면 시작 화면은 그것으로.
사용: python3 make-images.py [res 폴더]"""
import re, sys
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw, ImageOps

HERE = Path(__file__).resolve().parent
RES = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE / 'android/app/src/main/res'
FIT = Image.Resampling.LANCZOS


def find(name):
    hit = [p for e in ('png', 'jpg', 'jpeg', 'webp') if (p := HERE / 'images' / f'{name}.{e}').is_file()]
    if len(hit) > 1:
        sys.exit(f'images에 {name} 사진이 여러 장입니다. 하나만 남기세요: ' + ', '.join(p.name for p in hit))
    return ImageOps.exif_transpose(Image.open(hit[0])).convert('RGBA') if hit else None


def center(img, w, h, size, bg):
    """bg 바탕 한가운데에 img를 size 안에 들어가게 놓는다"""
    out, i = Image.new('RGBA', (w, h), bg), ImageOps.contain(img, (size, size), FIT)
    out.alpha_composite(i, ((w - i.width) // 2, (h - i.height) // 2))
    return out


icon, splash = find('icon'), find('splash')
n = 0
if icon:
    if min(icon.size) < 432:
        print(f'주의: 아이콘 사진이 작아 흐릴 수 있습니다 {icon.size} (1024x1024 권장)')
    c = icon.getpixel((0, 0))
    bg = (*c[:3], 255) if c[3] == 255 else (255, 255, 255, 255)   # 바탕색: 사진 왼쪽 위 색, 투명하면 흰색
    for f in sorted(RES.glob('mipmap-*/ic_launcher*.png')):
        s = Image.open(f).width
        if 'foreground' in f.name:
            out = center(icon, s, s, round(s * 2 / 3), (*bg[:3], 0))   # 가장자리는 폰이 잘라 내므로 가운데 2/3에
        else:
            out = center(icon, s, s, s, bg)
            if 'round' in f.name:
                m = Image.new('L', (s * 4, s * 4), 0)
                ImageDraw.Draw(m).ellipse((0, 0, s * 4 - 1, s * 4 - 1), fill=255)
                out.putalpha(ImageChops.multiply(out.getchannel('A'), m.resize((s, s), FIT)))
        out.save(f); n += 1
    x = RES / 'values/ic_launcher_background.xml'
    t, k = re.subn(r'#[0-9A-Fa-f]{6,8}(?=</color>)', '#%02X%02X%02X' % bg[:3], x.read_text(encoding='utf-8'))
    assert k == 1, '아이콘 바탕색을 찾지 못함'
    x.write_text(t, encoding='utf-8')
if icon or splash:
    for f in sorted(RES.glob('drawable*/splash.png')):
        w, h = Image.open(f).size
        if splash:
            out = Image.new('RGBA', (w, h), (255, 255, 255, 255))
            out.alpha_composite(ImageOps.fit(splash, (w, h), FIT))
        else:
            out = center(icon, w, h, round(min(w, h) * .5), bg)
        out.convert('RGB').save(f); n += 1
print(f'이미지 {n}장을 만들었습니다' if n else 'images에 사진이 없어 원래 이미지를 씁니다')
