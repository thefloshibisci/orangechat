# -*- coding: utf-8 -*-
"""Build a WatermelonChatTheme v2 ZIP from your own background image(s).

This is the "send an image to the model / pick your own picture" workflow: put your
picture(s) anywhere, run this script (or ask the model to run it), import the
resulting ZIP in WatermelonChat and apply it.

Examples:
  python tools/build_theme_from_image.py \
      --light D:/pics/my-sunset.jpg --dark D:/pics/my-sunset-night.jpg \
      --name "星夜" --id com.example.starrynight --author "Me" --base sunset

  # one image for both light/dark, no bundled fonts, fresh mint palette:
  python tools/build_theme_from_image.py --light pic.png --name "My Mint" \
      --id com.example.mymint --base mint --no-fonts

Notes / limits (same as the v2 spec):
  * background image: jpg / png / webp / gif, each <= 8 MB, saved as high-quality JPEG
    (we resize to max 1920px on the long edge and re-encode if the file is larger);
  * only use pictures you have the right to use — they end up inside the theme ZIP;
  * palette comes from --base (sunset = warm, mint = fresh); fonts are the bundled
    OFL ZCOOL fonts unless --no-fonts; demo illustrations/loading GIF are demo-only
    and are never included in custom themes (use --no-fonts to drop fonts too);
  * output: release/custom-themes/<slug>-<version>.zip (deterministic-ish ZIP).
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import shutil
import sys
import zipfile
from pathlib import Path
from typing import Any, Dict, List, Tuple

from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
import build_demo_theme_packages as demo  # noqa: E402

FIXED_DATE = (2026, 1, 1, 0, 0, 0)
MAX_IMAGE_BYTES = 8 * 1024 * 1024


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def prepare_background(src: Path, work: Path, out_name: str) -> bytes:
    """Open user image, normalise EXIF rotation, downscale to <=1920px and encode JPEG <=8MB."""
    if not src.is_file():
        raise SystemExit(f'image not found: {src}')
    with Image.open(src) as raw:
        img = ImageOps.exif_transpose(raw).convert('RGB')
    w, h = img.size
    scale = min(1.0, 1920.0 / max(w, h))
    if scale < 1.0:
        img = img.resize((max(1, int(w * scale)), max(1, int(h * scale))), Image.Resampling.LANCZOS)
    data = b''
    for quality in (90, 86, 82, 78, 74, 70, 64, 58):
        buf = io.BytesIO()
        img.save(buf, format='JPEG', quality=quality, optimize=True, progressive=True)
        data = buf.getvalue()
        if len(data) <= MAX_IMAGE_BYTES:
            break
    if len(data) > MAX_IMAGE_BYTES:
        raise SystemExit(f'background image too large even after compression: {src}')
    (work / out_name).parent.mkdir(parents=True, exist_ok=True)
    (work / out_name).write_bytes(data)
    return data


def make_preview(theme: Dict[str, Any], bg_path: Path, work: Path) -> bytes:
    """Compose a 720x960 preview poster from the user's light background + theme name."""
    w, h = 720, 960
    with Image.open(bg_path) as raw:
        img = ImageOps.exif_transpose(raw).convert('RGB')
    # cover-crop to 720x960
    ratio = max(w / img.width, h / img.height)
    resized = img.resize((max(w, int(img.width * ratio + 0.5)), max(h, int(img.height * ratio + 0.5))),
                         Image.Resampling.LANCZOS)
    left = (resized.width - w) // 2
    top = (resized.height - h) // 2
    poster = resized.crop((left, top, left + w, top + h)).convert('RGBA')

    # top subtle shade (for the label) + bottom dark gradient for legible title text
    grad = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grad)
    for y in range(0, 130):
        t = 1.0 - y / 130.0
        gd.line([(0, y), (w, y)], fill=(18, 12, 8, int(110 * (t ** 1.3))))
    for y in range(h - 360, h):
        t = (y - (h - 360)) / 360.0
        gd.line([(0, y), (w, y)], fill=(18, 12, 8, int(200 * (t ** 1.4))))
    poster = Image.alpha_composite(poster, grad)
    d = ImageDraw.Draw(poster)

    ink = demo.hex_to_rgb(theme['tokens']['light']['extended']['textPrimary'])
    accent = demo.hex_to_rgb(theme['tokens']['light']['scheme']['primary'])
    try:
        f_title = ImageFont.truetype(str(demo.FONT_MAIN), 58)
        f_sub = ImageFont.truetype(str(demo.FONT_SECONDARY), 24)
        f_tiny = ImageFont.truetype(str(demo.FONT_SECONDARY), 17)
    except Exception:
        f_title = f_sub = f_tiny = ImageFont.load_default()

    # top label with soft shadow
    d.text((48, 42), 'WATERMELONCHAT THEME · v2 · CUSTOM BACKGROUND', font=f_tiny, fill=(255, 255, 255, 235))
    # bottom title + tagline
    d.text((48, h - 150), theme['name'], font=f_title, fill=(255, 255, 255, 255))
    d.text((50, h - 76), theme.get('tagline') or '自定义背景主题', font=f_sub, fill=(255, 246, 236, 240))
    # small palette dots from the base palette
    x = 50
    for key in ('primary', 'secondary', 'tertiary'):
        c = demo.hex_to_rgb(theme['tokens']['light']['scheme'][key])
        d.ellipse([x, h - 40, x + 18, h - 22], fill=c + (255,))
        x += 26
    buf = io.BytesIO()
    poster.convert('RGB').save(buf, format='PNG', optimize=True)
    return buf.getvalue()


def build_custom_zip(theme: Dict[str, Any], light_src: Path, dark_src: Path, out_dir: Path, args: argparse.Namespace) -> Path:
    slug = theme['slug']
    work = out_dir / '.work' / slug
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)

    resources: List[Tuple[str, str, str, bytes]] = []  # path, type, role, data
    light_rel = f'backgrounds/{slug}-light.jpg'
    dark_rel = f'backgrounds/{slug}-dark.jpg'
    light_bytes = prepare_background(light_src, work, light_rel)
    dark_bytes = prepare_background(dark_src, work, dark_rel)
    resources.append((light_rel, 'image', 'chatBackground.light', light_bytes))
    resources.append((dark_rel, 'image', 'chatBackground.dark', dark_bytes))

    preview_bytes = make_preview(theme, work / light_rel, work)
    (work / 'preview.png').write_bytes(preview_bytes)
    resources.insert(0, ('preview.png', 'image', 'preview', preview_bytes))

    if theme.get('typography'):
        for path, role in (('fonts/ZCOOLXiaoWei-Regular.ttf', 'font.main'),
                           ('fonts/ZCOOLKuaiLe-Regular.ttf', 'font.secondary')):
            data = demo.FONTS.joinpath(Path(path).name).read_bytes()
            target = work / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            resources.append((path, 'font', role, data))

    manifest = {
        'format': 'watermelonchat-theme',
        'schemaVersion': 2,
        'id': theme['id'],
        'name': theme['name'],
        'version': theme['version'],
        'author': theme['author'],
        'description': theme['description'],
        'license': theme['license'],
        'preview': 'preview.png',
        'compatibility': {'minAppVersion': '2.2.0', 'maxAppVersion': '2.99.99'},
        'resources': [
            {'path': path, 'type': kind, 'role': role, 'bytes': len(data), 'sha256': sha256_bytes(data)}
            for path, kind, role, data in resources
        ],
    }
    (work / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    tokens = theme['tokens']
    theme_json: Dict[str, Any] = {
        'id': theme['id'],
        'name': theme['name'],
        'appearance': 'auto',
        'shapes': theme['shapes'],
        'colors': {'light': tokens['light']['scheme'], 'dark': tokens['dark']['scheme']},
    }
    for group in ('extended', 'bubbles', 'reasoning', 'code', 'quote', 'toolCall', 'special', 'chatBackground'):
        theme_json[group] = {'light': tokens['light'][group], 'dark': tokens['dark'][group]}
    if theme.get('typography'):
        theme_json['typography'] = theme['typography']
    if theme.get('illustrations'):
        theme_json['illustrations'] = theme['illustrations']
    (work / 'theme.json').write_text(json.dumps(theme_json, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    entries = ['manifest.json', 'theme.json'] + sorted(p for p, _, _, _ in resources)
    out = out_dir / f"{slug}-{theme['version']}.zip"
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel in entries:
            info = zipfile.ZipInfo(rel, date_time=FIXED_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, (work / rel).read_bytes())
    out.write_bytes(buf.getvalue())
    shutil.rmtree(out_dir / '.work', ignore_errors=True)
    # keep a preview copy next to the ZIP for easy sharing
    previews = out_dir / 'previews'
    previews.mkdir(parents=True, exist_ok=True)
    (previews / f'{slug}-preview.png').write_bytes(preview_bytes)
    return out


def main() -> None:
    p = argparse.ArgumentParser(description='Build a WatermelonChatTheme v2 ZIP from your own background image(s)')
    p.add_argument('--light', required=True, type=Path, help='light-mode background image (jpg/png/webp/gif)')
    p.add_argument('--dark', type=Path, default=None, help='dark-mode background image (default: same as --light)')
    p.add_argument('--name', required=True, help='theme display name (<=80 chars)')
    p.add_argument('--id', required=True, help='theme id, e.g. com.example.starrynight (lowercase; [a-z0-9._-], 2..64)')
    p.add_argument('--author', required=True)
    p.add_argument('--version', default='1.0.0')
    p.add_argument('--tagline', default='')
    p.add_argument('--base', choices=['sunset', 'mint'], default='sunset',
                   help='base palette/tokens: sunset (warm) or mint (fresh)')
    p.add_argument('--no-fonts', action='store_true', help='do not bundle the OFL ZCOOL fonts; use app default typography')
    p.add_argument('--scale', choices=['crop', 'fit', 'fill', 'inside', 'none'], default='crop')
    p.add_argument('--alignment', default='center',
                   choices=['center', 'top', 'bottom', 'start', 'end', 'top_start', 'top_end', 'bottom_start', 'bottom_end'],
                   help='how the background image is aligned inside the chat viewport')
    p.add_argument('--out', type=Path, default=ROOT / 'release/custom-themes')
    args = p.parse_args()
    args.author = args.author.strip()
    if not 1 <= len(args.author) <= 80:
        p.error('--author must contain 1 to 80 characters')
    if args.author.lower() in {'orangechat', 'orangechat demo'}:
        p.error('--author must not use legacy OrangeChat placeholder names')

    import re
    if not re.match(r'^[a-z0-9][a-z0-9._-]{1,63}$', args.id):
        raise SystemExit('--id must match [a-z0-9][a-z0-9._-]{1,63}, e.g. com.example.starrynight')
    if args.id == 'watermelonchat.default':
        raise SystemExit('--id watermelonchat.default is reserved for the built-in default theme')
    if 'orangechat' in args.id.lower():
        raise SystemExit('new theme ids must not contain "orangechat"; use "watermelonchat" instead, e.g. com.watermelonchat.demo.mytheme')
    slug = args.id.split('.')[-1]
    if not re.match(r'^[a-z0-9][a-z0-9._-]{0,63}$', slug):
        raise SystemExit('the last dot-segment of --id must be a valid file slug ([a-z0-9][a-z0-9._-]*), e.g. com.example.starrynight')
    args.name = args.name.strip()
    if not args.name or len(args.name) > 80:
        raise SystemExit('--name must be 1..80 characters and not blank')
    if not re.match(r'^[0-9A-Za-z][0-9A-Za-z._+-]{0,39}$', args.version):
        raise SystemExit('--version must be 1..40 chars of [0-9A-Za-z._+-], e.g. 1.0.0')

    base = demo.sunset_theme() if args.base == 'sunset' else demo.mint_theme()
    base['id'] = args.id
    base['slug'] = slug
    base['name'] = args.name
    base['author'] = args.author
    base['version'] = args.version
    base['tagline'] = args.tagline.strip() or f"{args.name} · 我的自定义背景主题"
    base['description'] = f"{args.name}：使用自定义背景图片的 WatermelonChatTheme v2 主题（底色系沿用 {args.base} 预设；背景图由制作者提供）。"
    base['license'] = ('Theme configuration: MIT. Background image(s): provided by the theme author — '
                       'only use pictures you have the right to use. '
                       'Fonts (if bundled): ZCOOL XiaoWei & ZCOOL KuaiLe, SIL Open Font License 1.1.')

    light_rel = f'backgrounds/{slug}-light.jpg'
    dark_rel = f'backgrounds/{slug}-dark.jpg'
    for mode, rel, overlay in (('light', light_rel, None), ('dark', dark_rel, '#33000000')):
        bg = base['tokens'][mode]['chatBackground']
        bg['image'] = rel
        bg['scale'] = args.scale
        bg['alignment'] = args.alignment
        bg['opacity'] = 1.0
        bg['overlayColor'] = overlay
        bg['blurRadiusDp'] = 0
        # keep a sensible fallback colour if the image ever fails to render
        bg['color'] = base['tokens'][mode]['scheme']['background']
    if args.no_fonts:
        base['typography'] = None
    # 演示插图/加载 GIF 属于演示主题素材；自定义包不引用也不打包（避免悬空引用 warning）。
    base['illustrations'] = {}

    out = build_custom_zip(base, args.light, args.dark or args.light, args.out, args)
    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    size = out.stat().st_size
    print(f'built {out}')
    print(f'size={size} sha256={digest}')
    print(f'id={args.id} name={args.name} version={args.version}')
    print('import it in WatermelonChat: 设置 → 显示设置 → 主题外观 → 自定义主题管理 → WatermelonChat 主题包（新版 ZIP） → 导入 ZIP 主题包，或主题管理插件 → 导入 ZIP 主题')
    print('note: previews/' + slug + '-preview.png is the 720x960 poster used as manifest preview.')


if __name__ == '__main__':
    main()
