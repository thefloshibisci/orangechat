#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从背景图生成 WatermelonChatTheme v2 主题包（WorkBuddy 版，自包含、无需联网）。

需要 Python 3.9+ 与 Pillow：`python -m pip install pillow`。
底色/气泡/思考链/代码等完整 token 来自本技能自带的 `assets/base/{sunset,mint}.json`。

WorkBuddy 上架包受 3 MB 限制，**没有内置字体**：
  * 默认：主题不打包字体（使用 App 默认字体），预览海报用系统中文字体（找不到则用默认字体，可能显示方块）。
  * 需要站酷字体：用 `--fonts-dir` 指向含 `ZCOOLXiaoWei-Regular.ttf` 与 `ZCOOLKuaiLe-Regular.ttf` 的目录
    （可从 WatermelonChat 仓库 `tools/theme-assets/fonts/` 获取，SIL OFL 1.1；自行随发布目录附许可原文）。
  * `--preview-font` 可指定一个 .ttf/.otf/.ttc 用于预览海报。

用法:
    python build_theme_from_image.py --light my-day.jpg --dark my-night.jpg \
        --name "海盐汽水" --id com.shenyu.theme.seasalt --author 深屿 --base mint

    python build_theme_from_image.py --light one.jpg --name "My Mint" \
        --id com.xinxin.theme.mymint --author 馨馨 --base mint --fonts-dir D:/fonts

产物（默认输出到当前目录 watermelonchat-theme-output/）:
    <slug>-<version>.zip
    previews/<slug>-preview.png
之后运行: python check_theme.py <zip路径>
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
FIXED_DATE = (2026, 1, 1, 0, 0, 0)
MAX_IMAGE_BYTES = 8 * 1024 * 1024
FORBIDDEN_AUTHORS = {'orangechat', 'orangechat demo'}
ID_RE = re.compile(r'^[a-z0-9][a-z0-9._-]{1,63}$')
SLUG_RE = re.compile(r'^[a-z0-9][a-z0-9._-]{0,63}$')
VERSION_RE = re.compile(r'^[0-9A-Za-z][0-9A-Za-z._+-]{0,39}$')
FONT_MAIN_NAME = 'ZCOOLXiaoWei-Regular.ttf'
FONT_SECONDARY_NAME = 'ZCOOLKuaiLe-Regular.ttf'
SYSTEM_PREVIEW_FONTS = [
    'C:/Windows/Fonts/msyh.ttc', 'C:/Windows/Fonts/msyhbd.ttc', 'C:/Windows/Fonts/simhei.ttf',
    'C:/Windows/Fonts/simsun.ttc', 'C:/Windows/Fonts/Deng.ttf',
    '/System/Library/Fonts/PingFang.ttc', '/System/Library/Fonts/STHeiti Light.ttc',
    '/Library/Fonts/Arial Unicode.ttf',
    '/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc',
    '/usr/share/fonts/opentype/noto/NotoSansCJKsc-Regular.otf',
    '/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc',
    '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc',
    '/usr/share/fonts/truetype/wqy/wqy-microhei.ttc',
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def hex_to_rgb(value: str):
    raw = value.strip().lstrip('#')
    if len(raw) == 8:
        raw = raw[2:]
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


def resolve_preview_fonts(fonts_dir: Path | None, preview_font: Path | None) -> tuple[str | None, str | None]:
    """为预览海报选字体：优先自带/指定 OFL 字体，其次常见系统中文字体。"""
    main = None
    secondary = None
    if preview_font and Path(preview_font).is_file():
        main = str(preview_font)
        secondary = str(preview_font)
    if fonts_dir:
        m = Path(fonts_dir) / FONT_MAIN_NAME
        s = Path(fonts_dir) / FONT_SECONDARY_NAME
        if m.is_file():
            main = str(m)
        if s.is_file():
            secondary = str(s)
    if main is None:
        for cand in SYSTEM_PREVIEW_FONTS:
            if Path(cand).is_file():
                main = cand
                break
    if secondary is None:
        secondary = main
    return main, secondary


def make_preview(theme: dict[str, Any], bg_path: Path, out: Path, tagline: str,
                 font_main: str | None, font_secondary: str | None) -> tuple[bytes, bool]:
    """生成 720×960 预览海报；返回 (png_bytes, 是否用了可用字体)。"""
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
    used_font = False

    def load(path, size):
        if path:
            try:
                return ImageFont.truetype(path, size)
            except Exception:  # noqa: BLE001
                pass
        return ImageFont.load_default()

    f_title = load(font_main, 58)
    f_sub = load(font_secondary, 24)
    f_tiny = load(font_secondary, 17)
    used_font = bool(font_main)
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
    return data, used_font


def main() -> int:
    p = argparse.ArgumentParser(description='Build a WatermelonChatTheme v2 ZIP from background image(s) [WorkBuddy edition]')
    p.add_argument('--light', required=True, type=Path, help='浅色背景图 jpg/png/webp/gif')
    p.add_argument('--dark', type=Path, default=None, help='深色背景图（不传则复用 --light 并加 #33000000 遮罩）')
    p.add_argument('--name', required=True, help='主题显示名（1..80 字符）')
    p.add_argument('--id', required=True, help='主题 id，如 com.shenyu.theme.seasalt（小写）')
    p.add_argument('--author', required=True, help='作者署名（1..80 字符，禁止留空或使用 OrangeChat 占位名）')
    p.add_argument('--version', default='1.0.0')
    p.add_argument('--tagline', default='', help='预览海报副标题')
    p.add_argument('--base', choices=['sunset', 'mint'], default='sunset', help='配色/气泡/代码基底')
    p.add_argument('--fonts-dir', type=Path, default=None,
                   help='可选：含 ZCOOLXiaoWei-Regular.ttf 与 ZCOOLKuaiLe-Regular.ttf 的目录；传入才会打包字体')
    p.add_argument('--no-fonts', action='store_true', help='不打包字体（WorkBuddy 版默认即不打包）')
    p.add_argument('--preview-font', type=Path, default=None, help='可选：预览海报使用的中文字体文件（.ttf/.otf/.ttc）')
    p.add_argument('--scale', choices=['crop', 'fit', 'fill', 'inside', 'none'], default='crop')
    p.add_argument('--alignment', default='center',
                   choices=['center', 'top', 'bottom', 'start', 'end', 'top_start', 'top_end', 'bottom_start', 'bottom_end'])
    p.add_argument('--out', type=Path, default=None,
                   help='输出目录（默认：当前目录下 watermelonchat-theme-output/）')
    args = p.parse_args()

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

    fonts_dir = None if args.no_fonts else args.fonts_dir
    use_fonts = fonts_dir is not None
    if use_fonts:
        fonts_dir = Path(fonts_dir)
        for name in (FONT_MAIN_NAME, FONT_SECONDARY_NAME):
            if not (fonts_dir / name).is_file():
                raise SystemExit(f'--fonts-dir 缺少 {name}: {fonts_dir}')

    out_dir = (args.out if args.out is not None else Path.cwd() / 'watermelonchat-theme-output').resolve()
    base_path = ASSETS / 'base' / f'{args.base}.json'
    if not base_path.is_file():
        raise SystemExit(f'缺少基底模板: {base_path}')
    theme = json.loads(base_path.read_text(encoding='utf-8'))
    theme['id'] = args.id
    theme['name'] = args.name
    theme['appearance'] = 'auto'
    for mode in ('light', 'dark'):
        colors = theme.setdefault('colors', {}).setdefault(mode, {})
        if 'surfaceTint' not in colors and 'primary' in colors:
            colors['surfaceTint'] = colors['primary']
    theme.pop('illustrations', None)
    if use_fonts:
        theme['typography'] = {
            'mainFont': f'fonts/{FONT_MAIN_NAME}',
            'secondaryFont': f'fonts/{FONT_SECONDARY_NAME}',
            'scale': 1.0,
        }
    else:
        theme.pop('typography', None)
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
                    'only use pictures you have the right to use.')
    if use_fonts:
        license_text += ' Fonts: ZCOOL XiaoWei & ZCOOL KuaiLe, SIL Open Font License 1.1.'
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

    preview_main, preview_secondary = resolve_preview_fonts(Path(fonts_dir) if use_fonts else None, args.preview_font)
    preview_bytes, had_font = make_preview(theme, work / f'backgrounds/{slug}-light.jpg',
                                           work / 'preview.png', tagline, preview_main, preview_secondary)
    resources.insert(0, ('preview.png', 'image', 'preview', preview_bytes))

    if use_fonts:
        for fname, role in ((FONT_MAIN_NAME, 'font.main'), (FONT_SECONDARY_NAME, 'font.secondary')):
            data = (Path(fonts_dir) / fname).read_bytes()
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
    print(f'id={args.id} name={args.name} author={args.author} version={args.version} base={args.base} fonts={use_fonts}')
    print(f'preview: {preview_copy}')
    if not use_fonts:
        print('note: 未打包字体（WorkBuddy 版默认用 App 默认字体）；可加 --fonts-dir 打包 OFL 字体')
    if not had_font and any(ord(c) > 127 for c in args.name):
        print('note: 未找到可用中文字体，预览海报的中文可能显示为方块；可用 --preview-font 指定字体')
    print(f'next: python "{SKILL_DIR / "scripts" / "check_theme.py"}" "{out}"')
    print('import: 设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→ 导入 ZIP 主题包；或主题管理插件 → 导入 ZIP 主题')
    return 0


if __name__ == '__main__':
    sys.exit(main())
