#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从自己的背景图生成 WatermelonChatTheme v2 主题包（自包含、无需克隆仓库）。

只需要 Python 3.9+ 与 Pillow（`python -m pip install pillow`）。
底色/气泡/思考链/代码等完整 token 来自本技能自带的 `assets/base/{sunset,mint}.json`
（即官方演示包的主题 token 模板）；字体来自 `assets/fonts/`（SIL OFL 1.1），可用
`--no-fonts` 不打包。演示插图/加载 GIF 不包含在自定义主题中。

用法示例:
    python build_theme_from_image.py --light my-day.jpg --dark my-night.jpg \
        --name "海盐汽水" --id com.shenyu.theme.seasalt --author 深屿 --base mint

    python build_theme_from_image.py --light one.jpg --name "My Mint" \
        --id com.xinxin.theme.mymint --author 馨馨 --base mint --no-fonts

产物（默认输出到当前目录的 watermelonchat-theme-output/）:
    <slug>-<version>.zip
    previews/<slug>-preview.png
之后请运行: python check_theme.py <zip路径>
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import re
import shutil
import sys
import zipfile
from pathlib import Path
from typing import Any

try:
    from PIL import Image, ImageDraw, ImageFont, ImageOps
except ImportError:
    raise SystemExit('需要 Pillow 才能从图片生成主题：请先运行  python -m pip install pillow')

SKILL_DIR = Path(__file__).resolve().parent.parent
ASSETS = SKILL_DIR / 'assets'
FONT_MAIN = ASSETS / 'fonts' / 'ZCOOLXiaoWei-Regular.ttf'
FONT_SECONDARY = ASSETS / 'fonts' / 'ZCOOLKuaiLe-Regular.ttf'
FIXED_DATE = (2026, 1, 1, 0, 0, 0)
MAX_IMAGE_BYTES = 8 * 1024 * 1024
FORBIDDEN_AUTHORS = {'orangechat', 'orangechat demo'}
ID_RE = re.compile(r'^[a-z0-9][a-z0-9._-]{1,63}$')
SLUG_RE = re.compile(r'^[a-z0-9][a-z0-9._-]{0,63}$')
VERSION_RE = re.compile(r'^[0-9A-Za-z][0-9A-Za-z._+-]{0,39}$')


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def hex_to_rgb(value: str):
    raw = value.strip().lstrip('#')
    if len(raw) == 8:
        raw = raw[2:]  # AARRGGBB -> RRGGBB
    if len(raw) == 6 and all(c in '0123456789abcdefABCDEF' for c in raw):
        return tuple(int(raw[i:i + 2], 16) for i in (0, 2, 4))
    return (0, 0, 0)


def prepare_background(src: Path, work: Path, out_name: str) -> bytes:
    """EXIF 旋转、长边 ≤1920、重新编码 JPEG 到 ≤8MB。"""
    if not src.is_file():
        raise SystemExit(f'背景图不存在: {src}')
    try:
        with Image.open(src) as raw:
            img = ImageOps.exif_transpose(raw).convert('RGB')
    except Exception as ex:  # noqa: BLE001
        raise SystemExit(f'无法读取图片 {src}: {ex}')
    w, h = img.size
    scale = min(1.0, 1920.0 / max(w, h))
    if scale < 1.0:
        img = img.resize((max(1, int(w * scale)), max(1, int(h * scale))), Image.Resampling.LANCZOS)
    data = b''
    for quality in (90, 86, 82, 78, 74, 70, 64, 58, 52, 46):
        buf = io.BytesIO()
        img.save(buf, format='JPEG', quality=quality, optimize=True, progressive=True)
        data = buf.getvalue()
        if len(data) <= MAX_IMAGE_BYTES:
            break
    if len(data) > MAX_IMAGE_BYTES:
        raise SystemExit(f'图片压到最低质量仍超过 8 MB，请先手动缩小/压缩: {src}')
    target = work / out_name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(data)
    return data


def make_preview(theme: dict[str, Any], bg_path: Path, out: Path, tagline: str) -> bytes:
    """用浅色背景图生成 720×960 预览海报（带主题名、标语与主色点）。"""
    w, h = 720, 960
    with Image.open(bg_path) as raw:
        img = ImageOps.exif_transpose(raw).convert('RGB')
    ratio = max(w / img.width, h / img.height)
    resized = img.resize((max(w, int(img.width * ratio + 0.5)), max(h, int(img.height * ratio + 0.5))),
                         Image.Resampling.LANCZOS)
    left = (resized.width - w) // 2
    top = (resized.height - h) // 2
    poster = resized.crop((left, top, left + w, top + h)).convert('RGBA')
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
    try:
        f_title = ImageFont.truetype(str(FONT_MAIN), 58)
        f_sub = ImageFont.truetype(str(FONT_SECONDARY), 24)
        f_tiny = ImageFont.truetype(str(FONT_SECONDARY), 17)
    except Exception:  # noqa: BLE001
        f_title = f_sub = f_tiny = ImageFont.load_default()
    d.text((48, 42), 'WATERMELONCHAT THEME · v2 · CUSTOM BACKGROUND', font=f_tiny, fill=(255, 255, 255, 235))
    name = str(theme.get('name') or '')
    d.text((48, h - 150), name, font=f_title, fill=(255, 255, 255, 255))
    d.text((50, h - 76), tagline or '自定义背景主题', font=f_sub, fill=(255, 246, 236, 240))
    light = theme.get('colors', {}).get('light', {})
    x = 50
    for key in ('primary', 'secondary', 'tertiary'):
        c = hex_to_rgb(str(light.get(key, '#FFFFFF')))
        d.ellipse([x, h - 40, x + 18, h - 22], fill=c + (255,))
        x += 26
    buf = io.BytesIO()
    poster.convert('RGB').save(buf, format='PNG', optimize=True)
    data = buf.getvalue()
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(data)
    return data


def main() -> int:
    p = argparse.ArgumentParser(description='Build a WatermelonChatTheme v2 ZIP from your own background image(s)')
    p.add_argument('--light', required=True, type=Path, help='浅色背景图 jpg/png/webp/gif')
    p.add_argument('--dark', type=Path, default=None, help='深色背景图（不传则复用 --light 并加 #33000000 遮罩）')
    p.add_argument('--name', required=True, help='主题显示名（1..80 字符）')
    p.add_argument('--id', required=True, help='主题 id，如 com.shenyu.theme.seasalt（小写）')
    p.add_argument('--author', required=True, help='作者署名（1..80 字符，禁止留空或使用 OrangeChat 占位名）')
    p.add_argument('--version', default='1.0.0')
    p.add_argument('--tagline', default='', help='预览海报副标题')
    p.add_argument('--base', choices=['sunset', 'mint'], default='sunset', help='配色/气泡/代码基底')
    p.add_argument('--no-fonts', action='store_true', help='不打包站酷字体，使用 App 默认字体')
    p.add_argument('--scale', choices=['crop', 'fit', 'fill', 'inside', 'none'], default='crop')
    p.add_argument('--alignment', default='center',
                   choices=['center', 'top', 'bottom', 'start', 'end', 'top_start', 'top_end', 'bottom_start', 'bottom_end'])
    p.add_argument('--out', type=Path, default=None,
                   help='输出目录（默认：当前目录下 watermelonchat-theme-output/）')
    args = p.parse_args()

    # ---- 校验身份 ----
    if not ID_RE.match(args.id):
        raise SystemExit('--id 必须匹配 ^[a-z0-9][a-z0-9._-]{1,63}$，例如 com.shenyu.theme.seasalt')
    if args.id == 'watermelonchat.default':
        raise SystemExit('--id watermelonchat.default 是内置保留名，请换一个')
    if 'orangechat' in args.id.lower():
        raise SystemExit('新主题 id 不得包含 orangechat；建议使用自己的命名空间，如 com.shenyu.theme.seasalt')
    slug = args.id.rsplit('.', 1)[-1]
    if not SLUG_RE.match(slug):
        raise SystemExit('--id 最后一段必须是合法 slug（小写字母/数字/._-），例如 com.shenyu.theme.seasalt')
    args.name = args.name.strip()
    if not args.name or len(args.name) > 80:
        raise SystemExit('--name 必须是 1..80 字符且不能全为空白')
    args.author = args.author.strip()
    if not 1 <= len(args.author) <= 80:
        raise SystemExit('--author 必须是 1..80 字符且不能全为空白')
    if args.author.lower() in FORBIDDEN_AUTHORS:
        raise SystemExit('--author 不得使用 OrangeChat / OrangeChat Demo 等占位名，请填写实际作者署名')
    if not VERSION_RE.match(args.version):
        raise SystemExit('--version 必须是 1..40 字符的 [0-9A-Za-z._+-]，如 1.0.0')

    out_dir = (args.out if args.out is not None else Path.cwd() / 'watermelonchat-theme-output').resolve()
    base_path = ASSETS / 'base' / f'{args.base}.json'
    if not base_path.is_file():
        raise SystemExit(f'缺少基底模板: {base_path}')
    theme = json.loads(base_path.read_text(encoding='utf-8'))
    theme['id'] = args.id
    theme['name'] = args.name
    theme['appearance'] = 'auto'
    # 基底模板沿用官方演示的 35 个常用角色；为满足"写全 36 个角色"的标准，补上 surfaceTint（默认跟随 primary）。
    for mode in ('light', 'dark'):
        colors = theme.setdefault('colors', {}).setdefault(mode, {})
        if 'surfaceTint' not in colors and 'primary' in colors:
            colors['surfaceTint'] = colors['primary']
    # 自定义主题不包含也不引用演示插图/加载 GIF
    theme.pop('illustrations', None)
    if args.no_fonts:
        theme.pop('typography', None)
    else:
        theme['typography'] = {
            'mainFont': 'fonts/ZCOOLXiaoWei-Regular.ttf',
            'secondaryFont': 'fonts/ZCOOLKuaiLe-Regular.ttf',
            'scale': 1.0,
        }
    for mode, overlay in (('light', None), ('dark', '#33000000')):
        bg = theme.setdefault('chatBackground', {}).setdefault(mode, {})
        bg['image'] = f'backgrounds/{slug}-{mode}.jpg'
        bg['scale'] = args.scale
        bg['alignment'] = args.alignment
        bg['opacity'] = 1.0
        bg['overlayColor'] = overlay
        bg['blurRadiusDp'] = 0
        bg['color'] = theme['colors'][mode]['background']

    tagline = args.tagline.strip() or f'{args.name} · 我的自定义背景主题'
    description = (f'{args.name}：使用自定义背景图片的 WatermelonChatTheme v2 主题'
                   f'（底色系沿用 {args.base} 预设；背景图由制作者提供）。')
    if len(description) > 500:
        description = description[:500]
    license_text = ('Theme configuration: MIT. Background image(s): provided by the theme author — '
                    'only use pictures you have the right to use. '
                    'Fonts (if bundled): ZCOOL XiaoWei & ZCOOL KuaiLe, SIL Open Font License 1.1.')
    if len(license_text) > 300:
        license_text = license_text[:300]

    work = out_dir / '.work' / slug
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)

    resources: list[tuple[str, str, str, bytes]] = []
    light_bytes = prepare_background(args.light, work, f'backgrounds/{slug}-light.jpg')
    dark_bytes = prepare_background(args.dark or args.light, work, f'backgrounds/{slug}-dark.jpg')
    resources.append((f'backgrounds/{slug}-light.jpg', 'image', 'chatBackground.light', light_bytes))
    resources.append((f'backgrounds/{slug}-dark.jpg', 'image', 'chatBackground.dark', dark_bytes))

    preview_bytes = make_preview(theme, work / f'backgrounds/{slug}-light.jpg',
                                 work / 'preview.png', tagline)
    resources.insert(0, ('preview.png', 'image', 'preview', preview_bytes))

    if not args.no_fonts:
        for fname, role in (('ZCOOLXiaoWei-Regular.ttf', 'font.main'), ('ZCOOLKuaiLe-Regular.ttf', 'font.secondary')):
            data = (ASSETS / 'fonts' / fname).read_bytes()
            rel = f'fonts/{fname}'
            target = work / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            resources.append((rel, 'font', role, data))

    manifest = {
        'format': 'watermelonchat-theme',
        'schemaVersion': 2,
        'id': args.id,
        'name': args.name,
        'version': args.version,
        'author': args.author,
        'description': description,
        'license': license_text,
        'preview': 'preview.png',
        'compatibility': {'minAppVersion': '2.2.0', 'maxAppVersion': '2.99.99'},
        'resources': [
            {'path': path, 'type': kind, 'role': role, 'bytes': len(data), 'sha256': sha256_bytes(data)}
            for path, kind, role, data in resources
        ],
    }
    (work / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (work / 'theme.json').write_text(json.dumps(theme, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    entries = ['manifest.json', 'theme.json'] + sorted(p_ for p_, _, _, _ in resources)
    out = out_dir / f'{slug}-{args.version}.zip'
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel in entries:
            info = zipfile.ZipInfo(rel, date_time=FIXED_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, (work / rel).read_bytes())
    out.write_bytes(buf.getvalue())
    preview_copy = out_dir / 'previews' / f'{slug}-preview.png'
    preview_copy.parent.mkdir(parents=True, exist_ok=True)
    preview_copy.write_bytes(preview_bytes)
    shutil.rmtree(out_dir / '.work', ignore_errors=True)

    raw = out.read_bytes()
    print(f'built: {out}')
    print(f'size={len(raw)} sha256={hashlib.sha256(raw).hexdigest()}')
    print(f'id={args.id} name={args.name} author={args.author} version={args.version} base={args.base}')
    print(f'preview: {preview_copy}')
    print(f'next: python "{SKILL_DIR / "scripts" / "check_theme.py"}" "{out}"')
    print('import: 设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→ 导入 ZIP 主题包；或主题管理插件 → 导入 ZIP 主题')
    return 0


if __name__ == '__main__':
    sys.exit(main())
