"""Build the two WatermelonChatTheme v2 demo theme packages (self-drawn art + OFL fonts).

Everything visual in the demo packages is generated here from scratch with Pillow:
chat backgrounds, preview posters, empty-state illustrations and animated loading GIFs.
The only third-party assets are the two ZCOOL fonts under SIL OFL 1.1 (licence texts
are shipped next to the ZIPs in licenses/ and summarised in manifest.license).

Output (default release/watermelonchat-themes/):
  sunset-citrus-1.0.0.zip   # 落日橘光：完整示例（主/次字体、背景图、插图、加载 GIF、全套 token）
  mint-morning-1.0.0.zip    # 薄荷晨露：不带自定义字体的轻量示例（验证可选资源缺省回退）
  licenses/*.txt            # OFL 许可原文（字体文件本身在 ZIP 内 fonts/ 下）
  previews/*.png            # 各主题预览图副本（方便不进 ZIP 也能查看）
Usage:
  python tools/build_demo_theme_packages.py
  python tools/build_demo_theme_packages.py --out release/watermelonchat-themes
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import math
import random
import shutil
import zipfile
from pathlib import Path
from typing import Any, Dict, List, Sequence, Tuple

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'tools/theme-assets'
FONTS = ASSETS / 'fonts'
LICENSES = ASSETS / 'licenses'
DEFAULT_OUT = ROOT / 'release/watermelonchat-themes'
FIXED_DATE = (2026, 1, 1, 0, 0, 0)

FONT_MAIN = FONTS / 'ZCOOLXiaoWei-Regular.ttf'
FONT_SECONDARY = FONTS / 'ZCOOLKuaiLe-Regular.ttf'


def hex_to_rgb(value: str) -> Tuple[int, int, int]:
    value = value.lstrip('#')
    return int(value[0:2], 16), int(value[2:4], 16), int(value[4:6], 16)


def mix(a: str, b: str, t: float) -> Tuple[int, int, int]:
    ar, ag, ab = hex_to_rgb(a)
    br, bg, bb = hex_to_rgb(b)
    return (
        int(ar + (br - ar) * t),
        int(ag + (bg - ag) * t),
        int(ab + (bb - ab) * t),
    )


def gradient_array(w: int, h: int, stops: Sequence[Tuple[float, str]]) -> 'list[list[Tuple[int, int, int]]]':
    """Return a row-based vertical gradient (pure Python, no numpy dependency)."""
    rows: List[Tuple[int, int, int]] = []
    for y in range(h):
        t = y / max(1, h - 1)
        for i in range(len(stops) - 1):
            t0, c0 = stops[i]
            t1, c1 = stops[i + 1]
            if t0 <= t <= t1:
                local = 0.0 if t1 == t0 else (t - t0) / (t1 - t0)
                rows.append(mix(c0, c1, local))
                break
        else:
            rows.append(hex_to_rgb(stops[-1][1]))
    return [[rows[y]] * w for y in range(h)]


def make_gradient(w: int, h: int, stops: Sequence[Tuple[float, str]]) -> Image.Image:
    img = Image.new('RGB', (w, h))
    px = img.load()
    for y in range(h):
        t = y / max(1, h - 1)
        color = hex_to_rgb(stops[-1][1])
        for i in range(len(stops) - 1):
            t0, c0 = stops[i]
            t1, c1 = stops[i + 1]
            if t0 <= t <= t1:
                local = 0.0 if t1 == t0 else (t - t0) / (t1 - t0)
                color = mix(c0, c1, local)
                break
        for x in range(w):
            px[x, y] = color
    return img


def add_radial_glow(img: Image.Image, cx: float, cy: float, radius: float, color: str, strength: float) -> None:
    """Soft radial light using a downscaled mask + gaussian blur (alpha composite)."""
    w, h = img.size
    mask = Image.new('L', (w, h), 0)
    md = ImageDraw.Draw(mask)
    steps = 7
    for i in range(steps, 0, -1):
        rr = radius * i / steps
        alpha = int(255 * (1 - i / (steps + 1)) ** 1.8)
        md.ellipse([cx - rr, cy - rr * 0.92, cx + rr, cy + rr * 0.92], fill=alpha)
    mask = mask.filter(ImageFilter.GaussianBlur(radius * 0.18))
    glow = Image.new('RGB', (w, h), hex_to_rgb(color))
    img.paste(Image.composite(glow, img, mask.point(lambda v: int(v * strength))), (0, 0))


def add_grain(img: Image.Image, amount: int = 7, seed: int = 7) -> Image.Image:
    rng = random.Random(seed)
    w, h = img.size
    grain = Image.new('L', (w, h))
    grain.putdata([rng.randint(128 - amount, 128 + amount) for _ in range(w * h)])
    grain = grain.convert('RGB')
    return Image.blend(img, grain, 0.035)


def vgrad_alpha_mask(w: int, h: int, top_alpha: int, bottom_alpha: int) -> Image.Image:
    mask = Image.new('L', (w, h), 0)
    px = mask.load()
    for y in range(h):
        a = int(top_alpha + (bottom_alpha - top_alpha) * y / max(1, h - 1))
        for x in range(w):
            px[x, y] = a
    return mask


# ---------------------------------------------------------------------------
# Backgrounds
# ---------------------------------------------------------------------------

def draw_sunset_bg(dark: bool) -> Image.Image:
    w, h = 720, 1280
    if dark:
        stops = [(0.0, '#1B0F0A'), (0.35, '#2A1711'), (0.68, '#432116'), (1.0, '#160C08')]
        sun = '#FFB26B'
    else:
        stops = [(0.0, '#FFF2E3'), (0.32, '#FFE3C8'), (0.66, '#FFD1AC'), (1.0, '#FFC59B')]
        sun = '#FFE6B9'
    img = make_gradient(w, h, stops)
    add_radial_glow(img, w * 0.70, h * 0.27, h * 0.30, sun, 0.95 if dark else 0.8)
    add_radial_glow(img, w * 0.28, h * 0.52, h * 0.28, '#FFC07A' if not dark else '#7A3A1C', 0.36)

    layer = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    # distant clouds (soft, low contrast)
    cloud_color = (255, 244, 232, 110) if not dark else (255, 170, 120, 30)
    for (cx, cy, cw, ch) in [
        (w * 0.22, h * 0.15, 300, 62), (w * 0.80, h * 0.35, 260, 54),
        (w * 0.40, h * 0.46, 220, 44), (w * 0.12, h * 0.62, 200, 40),
    ]:
        for k in range(4):
            d.ellipse(
                [cx - cw / 2 + k * cw * 0.16, cy - ch / 2 - (k % 2) * ch * 0.22,
                 cx - cw / 2 + cw * 0.58 + k * cw * 0.16, cy + ch / 2],
                fill=cloud_color,
            )
    layer = layer.filter(ImageFilter.GaussianBlur(22))
    img = Image.alpha_composite(img.convert('RGBA'), layer).convert('RGB')

    # layered hills
    hills = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    hd = ImageDraw.Draw(hills)
    rng = random.Random(11)
    hill_specs = [
        (0.72, 0.17, (255, 183, 135, 150) if not dark else (92, 42, 24, 200), 0.0),
        (0.80, 0.14, (236, 136, 88, 185) if not dark else (62, 28, 16, 230), 1.3),
        (0.89, 0.12, (190, 92, 52, 210) if not dark else (32, 14, 9, 245), 2.6),
    ]
    for base, amp, color, phase in hill_specs:
        pts = [(0, h)]
        for x in range(0, w + 16, 16):
            y = h * base - math.sin(x / w * math.pi * 2.1 + phase + rng.uniform(-0.04, 0.04)) * h * amp
            pts.append((x, y))
        pts.append((w, h))
        hd.polygon(pts, fill=color)
    img = Image.alpha_composite(img.convert('RGBA'), hills).convert('RGB')

    # little birds / lights
    acc = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    ad = ImageDraw.Draw(acc)
    if dark:
        for _ in range(46):
            x = rng.randint(10, w - 10)
            y = rng.randint(10, int(h * 0.58))
            r = rng.choice([1, 1, 2])
            ad.ellipse([x - r, y - r, x + r, y + r], fill=(255, 226, 190, rng.randint(70, 170)))
    else:
        for (bx, by, s) in [(w * 0.56, h * 0.20, 12), (w * 0.62, h * 0.17, 9), (w * 0.48, h * 0.24, 8)]:
            ad.arc([bx - s, by - s * 0.5, bx, by + s * 0.4], 200, 340, fill=(120, 64, 38, 150), width=2)
            ad.arc([bx, by - s * 0.5, bx + s, by + s * 0.4], 200, 340, fill=(120, 64, 38, 150), width=2)
    img = Image.alpha_composite(img.convert('RGBA'), acc).convert('RGB')
    return add_grain(img, 5, 21)


def draw_mint_bg(dark: bool) -> Image.Image:
    w, h = 720, 1280
    if dark:
        stops = [(0.0, '#0B1411'), (0.42, '#13231C'), (0.76, '#1E352B'), (1.0, '#0C1511')]
        glow = '#7CD9BC'
    else:
        stops = [(0.0, '#F6FCF8'), (0.38, '#E4F6EC'), (0.72, '#D2EFE2'), (1.0, '#C4E8D9')]
        glow = '#FFFFFF'
    img = make_gradient(w, h, stops)
    add_radial_glow(img, w * 0.78, h * 0.18, h * 0.32, glow, 0.9 if dark else 0.7)
    add_radial_glow(img, w * 0.16, h * 0.62, h * 0.30, '#9DE4CF' if not dark else '#2C7A64', 0.45)

    layer = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    rng = random.Random(31)
    # soft bokeh bubbles
    for _ in range(16):
        rr = rng.randint(26, 110)
        cx = rng.randint(0, w)
        cy = rng.randint(60, int(h * 0.72))
        a = rng.randint(16, 46)
        color = (255, 255, 255, a) if not dark else (124, 217, 188, rng.randint(10, 26))
        d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], outline=color, width=2)
        d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(color[0], color[1], color[2], max(4, a // 3)))
    layer = layer.filter(ImageFilter.GaussianBlur(2))
    img = Image.alpha_composite(img.convert('RGBA'), layer).convert('RGB')

    # leaves at the bottom corners
    leaves = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    ld = ImageDraw.Draw(leaves)
    leaf_color = (124, 196, 170, 160) if not dark else (52, 112, 92, 200)
    leaf_color2 = (86, 170, 140, 185) if not dark else (38, 86, 70, 225)

    def leaf(cx: float, cy: float, length: float, width: float, angle: float, color: Tuple[int, int, int, int]) -> None:
        pts_top = []
        pts_bottom = []
        for i in range(21):
            t = i / 20
            x = length * t
            y = math.sin(t * math.pi) * width * 0.5 * (1 - 0.35 * t)
            ax = cx + x * math.cos(angle) - y * math.sin(angle)
            ay = cy + x * math.sin(angle) + y * math.cos(angle)
            bx = cx + x * math.cos(angle) + y * math.sin(angle)
            by = cy + x * math.sin(angle) - y * math.cos(angle)
            pts_top.append((ax, ay))
            pts_bottom.append((bx, by))
        ld.polygon(pts_top + pts_bottom[::-1], fill=color)

    for i in range(9):
        base_x = rng.choice([-20, w + 20])
        angle = (rng.uniform(-1.1, -0.35) if base_x < 0 else rng.uniform(math.pi + 0.35, math.pi + 1.1))
        leaf(base_x, h - rng.randint(0, 140), rng.randint(180, 340), rng.randint(54, 98), angle, leaf_color if i % 2 else leaf_color2)
    for i in range(5):
        leaf(rng.randint(40, w - 40), h + 20, rng.randint(110, 190), rng.randint(40, 68), -math.pi / 2 + rng.uniform(-0.5, 0.5), leaf_color2)
    leaves = leaves.filter(ImageFilter.GaussianBlur(1.2))
    img = Image.alpha_composite(img.convert('RGBA'), leaves).convert('RGB')

    acc = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    ad = ImageDraw.Draw(acc)
    if dark:
        for _ in range(34):
            x = rng.randint(10, w - 10)
            y = rng.randint(10, int(h * 0.5))
            r = rng.choice([1, 1, 2])
            ad.ellipse([x - r, y - r, x + r, y + r], fill=(190, 240, 224, rng.randint(50, 140)))
    img = Image.alpha_composite(img.convert('RGBA'), acc).convert('RGB')
    return add_grain(img, 5, 33)


# ---------------------------------------------------------------------------
# Empty-state illustration + loading GIF
# ---------------------------------------------------------------------------

def draw_empty_state(palette: Dict[str, str], motif: str) -> Image.Image:
    w, h = 480, 300
    img = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    main = palette['primary']
    soft = palette['primary_container']
    accent = palette['tertiary']
    ink = palette['ink']
    mr, mg, mb = hex_to_rgb(main)
    sr, sg, sb = hex_to_rgb(soft)
    ar, ag, ab = hex_to_rgb(accent)

    # ground / cloud
    for (cx, cy, rw, rh) in [(150, 232, 92, 34), (240, 224, 122, 46), (334, 234, 86, 32), (240, 244, 150, 30)]:
        d.ellipse([cx - rw, cy - rh, cx + rw, cy + rh], fill=(255, 252, 247, 245) if motif == 'sunset' else (250, 255, 252, 245))
    cloud_outline = (main[1:], 60) if False else None

    if motif == 'sunset':
        # sleepy little sun resting on a cloud
        cx, cy, r = 228, 166, 72
        for i in range(12):
            ang = i * math.pi / 6 + 0.26
            x1 = cx + math.cos(ang) * (r + 12)
            y1 = cy + math.sin(ang) * (r + 12)
            x2 = cx + math.cos(ang) * (r + 34)
            y2 = cy + math.sin(ang) * (r + 34)
            d.line([x1, y1, x2, y2], fill=(255, 178, 122, 220), width=9)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(mr, mg, mb, 255))
        d.ellipse([cx - r + 12, cy - r + 10, cx - r + 44, cy - r + 28], fill=(255, 255, 255, 80))
        # cheeks
        d.ellipse([cx - 52, cy + 8, cx - 26, cy + 26], fill=(255, 140, 110, 150))
        d.ellipse([cx + 26, cy + 8, cx + 52, cy + 26], fill=(255, 140, 110, 150))
        # closed happy eyes
        d.arc([cx - 40, cy - 16, cx - 14, cy + 8], 190, 350, fill=(74, 34, 16, 255), width=5)
        d.arc([cx + 14, cy - 16, cx + 40, cy + 8], 190, 350, fill=(74, 34, 16, 255), width=5)
        d.arc([cx - 14, cy + 12, cx + 14, cy + 34], 20, 160, fill=(74, 34, 16, 255), width=5)
        # leaf hat
        d.ellipse([cx - 30, cy - r - 34, cx + 6, cy - r - 8], fill=(86, 150, 96, 255))
        d.line([cx - 22, cy - r - 28, cx - 2, cy - r - 12], fill=(52, 104, 64, 255), width=3)
        # sparkles
        for (sx, sy, s) in [(86, 96, 10), (374, 116, 8), (344, 72, 6), (112, 154, 5)]:
            d.line([sx - s, sy, sx + s, sy], fill=(255, 190, 120, 230), width=3)
            d.line([sx, sy - s, sx, sy + s], fill=(255, 190, 120, 230), width=3)
    else:
        # sprout in a rounded pot
        cx = 240
        d.rounded_rectangle([cx - 56, 168, cx + 56, 246], radius=20, fill=(214, 240, 229, 255), outline=(124, 196, 170, 255), width=4)
        d.rounded_rectangle([cx - 66, 158, cx + 66, 180], radius=11, fill=(mr, mg, mb, 255))
        d.line([cx, 160, cx, 92], fill=(52, 112, 92, 255), width=8)
        d.ellipse([cx - 74, 74, cx - 2, 132], fill=(mr, mg, mb, 255))
        d.ellipse([cx + 2, 54, cx + 82, 120], fill=(ar, ag, ab, 255))
        d.line([cx - 54, 104, cx - 20, 112], fill=(255, 255, 255, 120), width=4)
        d.line([cx + 24, 90, cx + 56, 82], fill=(255, 255, 255, 110), width=4)
        for (sx, sy, s) in [(116, 104, 9), (366, 88, 8), (346, 170, 5), (134, 190, 5)]:
            d.ellipse([sx - s, sy - s, sx + s, sy + s], outline=(mr, mg, mb, 200), width=3)
    # small dots
    rng = random.Random(3)
    for _ in range(9):
        x = rng.randint(40, w - 40)
        y = rng.randint(36, h - 70)
        r = rng.choice([2, 3, 4])
        d.ellipse([x - r, y - r, x + r, y + r], fill=(mr, mg, mb, rng.randint(60, 130)))
    return img


def draw_loading_gif(palette: Dict[str, str], motif: str) -> bytes:
    size = 96
    frames: List[Image.Image] = []
    main = hex_to_rgb(palette['primary'])
    accent = hex_to_rgb(palette['tertiary'])
    soft = hex_to_rgb(palette['primary_container'])
    frame_count = 16
    for i in range(frame_count):
        img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        # soft halo
        d.ellipse([10, 10, size - 10, size - 10], fill=(soft[0], soft[1], soft[2], 90))
        cx = cy = size / 2
        if motif == 'sunset':
            # orbiting little sparks + pulsing sun
            pulse = 0.5 + 0.5 * math.sin(i / frame_count * math.pi * 2)
            rr = 15 + pulse * 4
            d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(main[0], main[1], main[2], 255))
            for k in range(8):
                ang = k * math.pi / 4 + i * math.pi * 2 / frame_count
                x1 = cx + math.cos(ang) * (rr + 6)
                y1 = cy + math.sin(ang) * (rr + 6)
                x2 = cx + math.cos(ang) * (rr + 13)
                y2 = cy + math.sin(ang) * (rr + 13)
                d.line([x1, y1, x2, y2], fill=(main[0], main[1], main[2], 230), width=5)
            d.arc([cx - 8, cy - 6, cx - 1, cy + 3], 190, 350, fill=(74, 34, 16, 255), width=2)
            d.arc([cx + 1, cy - 6, cx + 8, cy + 3], 190, 350, fill=(74, 34, 16, 255), width=2)
            d.arc([cx - 4, cy + 2, cx + 4, cy + 8], 20, 160, fill=(74, 34, 16, 255), width=2)
        else:
            # leaf orbiting a droplet
            for k in range(3):
                ang = k * 2 * math.pi / 3 + i * math.pi * 2 / frame_count
                ox = cx + math.cos(ang) * 25
                oy = cy + math.sin(ang) * 25
                col = main if k == 0 else accent
                d.ellipse([ox - 9, oy - 5, ox + 9, oy + 5], fill=(col[0], col[1], col[2], 240))
            d.ellipse([cx - 12, cy - 12, cx + 12, cy + 12], fill=(main[0], main[1], main[2], 255))
            d.ellipse([cx - 8, cy - 9, cx + 2, cy - 1], fill=(255, 255, 255, 110))
        frames.append(img.convert('P', palette=Image.Palette.ADAPTIVE, colors=64))
    buf = io.BytesIO()
    frames[0].save(
        buf, format='GIF', save_all=True, append_images=frames[1:],
        duration=80, loop=0, disposal=2, transparency=0, optimize=False,
    )
    return buf.getvalue()


# ---------------------------------------------------------------------------
# Preview poster
# ---------------------------------------------------------------------------

def draw_preview(theme: Dict[str, Any]) -> Image.Image:
    w, h = 720, 960
    light = theme['tokens']['light']
    dark = theme['tokens']['dark']
    bg = theme['preview_bg']
    img = make_gradient(w, h, bg).convert('RGBA')

    # dark accent strip at the very bottom
    strip = Image.new('RGBA', (w, 150), (0, 0, 0, 0))
    sd = ImageDraw.Draw(strip)
    sd.rectangle([0, 0, w, 150], fill=hex_to_rgb(dark['scheme']['surface']) + (255,))
    img.alpha_composite(strip, (0, h - 150))

    d = ImageDraw.Draw(img)
    ink = hex_to_rgb(light['extended']['textPrimary'])
    sub = hex_to_rgb(light['extended']['textSecondary'])
    primary = hex_to_rgb(light['scheme']['primary'])
    on_primary = hex_to_rgb(light['scheme']['onPrimary'])
    card = hex_to_rgb(light['extended']['cardBackground'])
    border = hex_to_rgb(light['extended']['cardBorder'])
    accent = hex_to_rgb(light['extended']['specialText'])

    f_title = ImageFont.truetype(str(FONT_MAIN), 62)
    f_sub = ImageFont.truetype(str(FONT_SECONDARY), 26)
    f_small = ImageFont.truetype(str(FONT_SECONDARY), 20)
    f_tiny = ImageFont.truetype(str(FONT_SECONDARY), 16)
    f_chat = ImageFont.truetype(str(FONT_MAIN), 22)

    # brand line
    d.text((54, 46), 'WATERMELONCHAT THEME · v2', font=f_tiny, fill=sub)
    d.text((52, 66), theme['name'], font=f_title, fill=ink)
    d.text((56, 152), theme['tagline'], font=f_sub, fill=accent)

    # palette swatches
    swatch_colors = ['primary', 'secondary', 'tertiary', 'primaryContainer', 'surface', 'background']
    x = 54
    for key in swatch_colors:
        c = hex_to_rgb(theme['tokens']['light']['scheme'].get(key, '#cccccc'))
        d.rounded_rectangle([x, 208, x + 62, 250], radius=16, fill=c, outline=(0, 0, 0, 22), width=1)
        x += 74
    d.text((56, 262), 'LIGHT / DARK · 气泡 · 思考链 · 代码块 · 背景 · 字体 · 插图', font=f_tiny, fill=sub)

    # mock chat card
    cx0, cy0, cx1, cy1 = 52, 304, w - 52, 764
    shadow = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([cx0 + 4, cy0 + 12, cx1 + 4, cy1 + 12], radius=36, fill=(60, 30, 10, 50))
    shadow = shadow.filter(ImageFilter.GaussianBlur(16))
    img = Image.alpha_composite(img, shadow)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([cx0, cy0, cx1, cy1], radius=36, fill=card + (250,), outline=border, width=2)

    # mock chat content
    d.text((cx0 + 30, cy0 + 20), '西瓜瓣', font=f_sub, fill=ink)
    d.text((cx1 - 126, cy0 + 24), '主题预览', font=f_tiny, fill=sub)

    # user bubble (right)
    ub = light['bubbles']['user']
    ut = light['bubbles']['assistant']
    user_c = hex_to_rgb(ub['background'])
    user_ink = hex_to_rgb(ub['text'])
    ai_c = hex_to_rgb(ut['background'])
    ai_ink = hex_to_rgb(ut['text'])
    user_text = '这个主题好好看，气泡和背景都换了吗？'
    tw = d.textlength(user_text, font=f_chat)
    ux1 = cx1 - 30
    ux0 = ux1 - tw - 44
    uy0 = cy0 + 74
    d.rounded_rectangle([ux0, uy0, ux1, uy0 + 52], radius=22, fill=user_c)
    d.text((ux0 + 22, uy0 + 12), user_text, font=f_chat, fill=user_ink)

    # thinking card
    r = light['reasoning']
    tx0, ty0 = cx0 + 30, cy0 + 142
    d.rounded_rectangle([tx0, ty0, cx1 - 120, ty0 + 70], radius=18, fill=hex_to_rgb(r['background']), outline=hex_to_rgb(r['border']), width=2)
    d.text((tx0 + 18, ty0 + 11), '✦ 思考了 2 步', font=f_tiny, fill=hex_to_rgb(r['title']))
    d.text((tx0 + 18, ty0 + 36), '先确认整套视觉风格，再检查对比度…', font=f_tiny, fill=hex_to_rgb(r['text']))

    # assistant bubble
    ax0, ay0 = cx0 + 30, cy0 + 228
    ax1, ay1 = cx1 - 40, cy0 + 352
    d.rounded_rectangle([ax0, ay0, ax1, ay1], radius=24, fill=ai_c, outline=hex_to_rgb(ut['border']), width=2)
    d.text((ax0 + 20, ay0 + 14), '已经换好啦～整套主题一起变化：', font=f_chat, fill=ai_ink)
    d.text((ax0 + 20, ay0 + 46), '配色、气泡、思考链、代码块、背景与字体。', font=f_chat, fill=ai_ink)
    # code chip
    code = light['code']
    d.rounded_rectangle([ax0 + 20, ay0 + 84, ax1 - 20, ay1 - 12], radius=12, fill=hex_to_rgb(code['headerBackground']), outline=hex_to_rgb(code['border']), width=1)
    d.text((ax0 + 34, ay0 + 94), 'val theme = OrangeTheme.preview()', font=f_tiny, fill=hex_to_rgb(code['syntax']['keyword']))

    # input bar
    ext = light['extended']
    d.rounded_rectangle([cx0 + 26, cy1 - 66, cx1 - 26, cy1 - 18], radius=22, fill=hex_to_rgb(ext['inputBackground']), outline=hex_to_rgb(ext['inputBorder']), width=2)
    d.text((cx0 + 48, cy1 - 52), '说点什么…', font=f_small, fill=hex_to_rgb(ext['textPlaceholder']))
    d.rounded_rectangle([cx1 - 108, cy1 - 58, cx1 - 42, cy1 - 26], radius=16, fill=primary)
    d.text((cx1 - 94, cy1 - 52), '发送', font=f_tiny, fill=on_primary)

    # bottom: dark strip summary
    dy = h - 150
    dk = dark['scheme']
    d.text((54, dy + 26), theme['name'] + ' · 深色模式', font=f_sub, fill=hex_to_rgb(dk['onSurface']))
    palette_dark = [dk['primary'], dk['secondary'], dk['tertiary'], dk['surfaceContainerHigh'], dk['surface']]
    x = 54
    for c in palette_dark:
        d.rounded_rectangle([x, dy + 70, x + 52, dy + 106], radius=14, fill=hex_to_rgb(c), outline=(255, 255, 255, 30), width=1)
        x += 64
    foot = 'WatermelonChatTheme v2 · 自动跟随明暗'
    fw = d.textlength(foot, font=f_tiny)
    d.text((w - 54 - fw, dy + 84), foot, font=f_tiny, fill=hex_to_rgb(dk['onSurfaceVariant']))
    return img.convert('RGB')


# ---------------------------------------------------------------------------
# Theme definitions
# ---------------------------------------------------------------------------

def sunset_theme() -> Dict[str, Any]:
    light_scheme = {
        'primary': '#E56B2C', 'onPrimary': '#FFFFFF', 'primaryContainer': '#FFDBC8', 'onPrimaryContainer': '#4A1A00',
        'secondary': '#8A5A3C', 'onSecondary': '#FFFFFF', 'secondaryContainer': '#FFE1CC', 'onSecondaryContainer': '#341C0D',
        'tertiary': '#3E7C8A', 'onTertiary': '#FFFFFF', 'tertiaryContainer': '#C5ECF3', 'onTertiaryContainer': '#0A353F',
        'error': '#BA1A1A', 'onError': '#FFFFFF', 'errorContainer': '#FFDAD6', 'onErrorContainer': '#410002',
        'background': '#FFF7EF', 'onBackground': '#2C1D14', 'surface': '#FFF7EF', 'onSurface': '#2C1D14',
        'surfaceVariant': '#F6E0D2', 'onSurfaceVariant': '#6E5345', 'outline': '#A2836F', 'outlineVariant': '#E8CDBB',
        'scrim': '#000000', 'inverseSurface': '#3B2A20', 'inverseOnSurface': '#FFEDE2', 'inversePrimary': '#FFB68F',
        'surfaceDim': '#F0D9C9', 'surfaceBright': '#FFF7EF', 'surfaceContainerLowest': '#FFFFFF',
        'surfaceContainerLow': '#FFF2E8', 'surfaceContainer': '#FCECE0', 'surfaceContainerHigh': '#F8E4D6',
        'surfaceContainerHighest': '#F2DCCD',
    }
    dark_scheme = {
        'primary': '#FFB68F', 'onPrimary': '#5B2100', 'primaryContainer': '#7F340E', 'onPrimaryContainer': '#FFDBC8',
        'secondary': '#E7BDA6', 'onSecondary': '#442A1B', 'secondaryContainer': '#5D4030', 'onSecondaryContainer': '#FFDCC7',
        'tertiary': '#8FD4E0', 'onTertiary': '#053640', 'tertiaryContainer': '#24505A', 'onTertiaryContainer': '#C5ECF3',
        'error': '#FFB4AB', 'onError': '#690005', 'errorContainer': '#93000A', 'onErrorContainer': '#FFDAD6',
        'background': '#1E130D', 'onBackground': '#F5DED0', 'surface': '#1E130D', 'onSurface': '#F5DED0',
        'surfaceVariant': '#4E372C', 'onSurfaceVariant': '#D7C1B2', 'outline': '#A08A7B', 'outlineVariant': '#544035',
        'scrim': '#000000', 'inverseSurface': '#F5DED0', 'inverseOnSurface': '#3B2A20', 'inversePrimary': '#E56B2C',
        'surfaceDim': '#1E130D', 'surfaceBright': '#463128', 'surfaceContainerLowest': '#180D08',
        'surfaceContainerLow': '#271A13', 'surfaceContainer': '#2B1D16', 'surfaceContainerHigh': '#36261D',
        'surfaceContainerHighest': '#423026',
    }
    light = {
        'scheme': light_scheme,
        'extended': {
            'cardBackground': '#FFFDFB', 'cardBorder': '#F3DED0', 'menuBackground': '#FFF9F4', 'dialogBackground': '#FFFAF6',
            'inputBackground': '#FFF1E5', 'inputBorder': '#EFD3BF', 'divider': '#F2E1D5', 'shadow': '#402B1200',
            'selected': '#FFE4D3', 'statusBar': '#FFF7EF', 'navigationBar': '#FFF7EF',
            'textPrimary': '#2C1D14', 'textSecondary': '#7C5F4E', 'textPlaceholder': '#B49A88',
            'inputText': '#2C1D14', 'timestampText': '#A98A76', 'specialText': '#99471B',
        },
        'bubbles': {
            'user': {'background': '#E56B2C', 'text': '#FFFFFF', 'border': '#C9581E', 'borderWidthDp': 0,
                     'shadow': {'color': '#40B84A14', 'elevationDp': 2}, 'cornerRadiusDp': 20, 'opacity': 1.0},
            'assistant': {'background': '#FFFDFB', 'text': '#2C1D14', 'border': '#F0D6C4', 'borderWidthDp': 1,
                          'shadow': {'color': '#1F8A4B20', 'elevationDp': 1}, 'cornerRadiusDp': 20, 'opacity': 1.0},
        },
        'reasoning': {'background': '#FFF0E3', 'text': '#6B4E3D', 'title': '#C25A22',
                      'collapsedBackground': '#FFF0E3', 'expandedBackground': '#FFF0E3', 'border': '#F0D4BF',
                      'cornerRadiusDp': 16, 'opacity': 1.0},
        'code': {
            'background': '#FFF9F3', 'text': '#3A281D', 'border': '#F0D8C6', 'headerBackground': '#FCEBDE',
            'syntax': {'keyword': '#B02A5B', 'string': '#3F7A3A', 'number': '#B45309', 'comment': '#A08A7B',
                       'function': '#2F6FB0', 'operator': '#7A4E36', 'punctuation': '#6E5546', 'className': '#8A4B1E',
                       'property': '#9A4A20', 'boolean': '#B45309', 'variable': '#3B2A20', 'tag': '#B02A5B',
                       'attrName': '#B45309', 'attrValue': '#3F7A3A', 'fallback': '#3B2A20'},
        },
        'quote': {'background': '#FFF1E4', 'border': '#E56B2C', 'text': '#6B4E3D'},
        'toolCall': {'background': '#FFF2E7', 'text': '#4A3325', 'border': '#F0D4BF',
                     'running': '#C25A22', 'success': '#3E7B45', 'error': '#BA1A1A'},
        'special': {'text': '#99471B', 'background': '#FFE8D3', 'border': '#FFC99F'},
        'chatBackground': {'color': '#FFF2E4', 'image': 'backgrounds/sunset-light.jpg', 'scale': 'crop',
                           'alignment': 'bottom', 'opacity': 1.0, 'overlayColor': '#1AFFE7D2', 'blurRadiusDp': 0},
    }
    dark = {
        'scheme': dark_scheme,
        'extended': {
            'cardBackground': '#2A1C15', 'cardBorder': '#4C362A', 'menuBackground': '#271912', 'dialogBackground': '#2D1F17',
            'inputBackground': '#302119', 'inputBorder': '#583E2F', 'divider': '#443025', 'shadow': '#80000000',
            'selected': '#5C3723', 'statusBar': '#1E130D', 'navigationBar': '#1E130D',
            'textPrimary': '#F5DED0', 'textSecondary': '#CDB2A0', 'textPlaceholder': '#9B7F6D',
            'inputText': '#F5DED0', 'timestampText': '#AD9483', 'specialText': '#FFB68F',
        },
        'bubbles': {
            'user': {'background': '#FFB68F', 'text': '#3D1602', 'border': '#FFB68F', 'borderWidthDp': 0,
                     'shadow': {'color': '#40000000', 'elevationDp': 2}, 'cornerRadiusDp': 20, 'opacity': 1.0},
            'assistant': {'background': '#2E2018', 'text': '#F5DED0', 'border': '#523A2C', 'borderWidthDp': 1,
                          'shadow': {'color': '#66000000', 'elevationDp': 1}, 'cornerRadiusDp': 20, 'opacity': 1.0},
        },
        'reasoning': {'background': '#2B1C14', 'text': '#D9C0B0', 'title': '#FFB68F',
                      'collapsedBackground': '#2B1C14', 'expandedBackground': '#2B1C14', 'border': '#4F382B',
                      'cornerRadiusDp': 16, 'opacity': 1.0},
        'code': {
            'background': '#170F0A', 'text': '#F5DED0', 'border': '#3C2A20', 'headerBackground': '#24170F',
            'syntax': {'keyword': '#FF9E7A', 'string': '#B7D68A', 'number': '#FFC46B', 'comment': '#8E7668',
                       'function': '#8FD4E0', 'operator': '#E7BDA7', 'punctuation': '#D8C2B3', 'className': '#FFD48A',
                       'property': '#FFB68F', 'boolean': '#FFC46B', 'variable': '#F5DED0', 'tag': '#FF9E7A',
                       'attrName': '#FFC46B', 'attrValue': '#B7D68A', 'fallback': '#F5DED0'},
        },
        'quote': {'background': '#2B1C14', 'border': '#FFB68F', 'text': '#D9C0B0'},
        'toolCall': {'background': '#2B1C14', 'text': '#EBD4C4', 'border': '#4F382B',
                     'running': '#FFB68F', 'success': '#9BCB8A', 'error': '#FFB4AB'},
        'special': {'text': '#FFD2B4', 'background': '#4B2A17', 'border': '#7C4527'},
        'chatBackground': {'color': '#1E130D', 'image': 'backgrounds/sunset-dark.jpg', 'scale': 'crop',
                           'alignment': 'bottom', 'opacity': 1.0, 'overlayColor': '#33000000', 'blurRadiusDp': 0},
    }
    return {
        'id': 'com.watermelonchat.demo.sunset',
        'slug': 'sunset-citrus',
        'name': '落日橘光',
        'tagline': 'Sunset Citrus · 暖橘色的傍晚，刚好落在聊天里',
        'version': '1.0.0',
        'author': '深屿',
        'description': '完整示例主题：暖橘渐变聊天背景、圆润气泡、琥珀色思考链、暖色代码高亮，主字体站酷小薇 + 次字体站酷快乐体；含空状态插图与加载动图。',
        'license': 'Theme artwork & config: MIT (WatermelonChat demo). Fonts: ZCOOL XiaoWei & ZCOOL KuaiLe, SIL Open Font License 1.1 (see licenses/).',
        'appearance': 'auto',
        'tokens': {'light': light, 'dark': dark},
        'preview_bg': [(0.0, '#FFF3E5'), (0.55, '#FFE0C4'), (1.0, '#FFD0AE')],
        'typography': {'mainFont': 'fonts/ZCOOLXiaoWei-Regular.ttf', 'secondaryFont': 'fonts/ZCOOLKuaiLe-Regular.ttf', 'scale': 1.0},
        'illustrations': {'emptyState': 'illustrations/empty-state.png', 'loading': 'illustrations/loading.gif'},
        'shapes': {'cornerSmallDp': 12, 'cornerMediumDp': 18, 'cornerLargeDp': 26},
        'motif': 'sunset',
        'palette': {'primary': '#E56B2C', 'primary_container': '#FFDBC8', 'tertiary': '#3E7C8A', 'ink': '#4A1A00'},
    }


def mint_theme() -> Dict[str, Any]:
    light_scheme = {
        'primary': '#1F8A70', 'onPrimary': '#FFFFFF', 'primaryContainer': '#B8F0DE', 'onPrimaryContainer': '#00382B',
        'secondary': '#4E635B', 'onSecondary': '#FFFFFF', 'secondaryContainer': '#D2E8DF', 'onSecondaryContainer': '#0B1F1A',
        'tertiary': '#3E6B8A', 'onTertiary': '#FFFFFF', 'tertiaryContainer': '#C6E7FF', 'onTertiaryContainer': '#0A344E',
        'error': '#BA1A1A', 'onError': '#FFFFFF', 'errorContainer': '#FFDAD6', 'onErrorContainer': '#410002',
        'background': '#F5FBF7', 'onBackground': '#17201C', 'surface': '#F5FBF7', 'onSurface': '#17201C',
        'surfaceVariant': '#DCE9E2', 'onSurfaceVariant': '#40534B', 'outline': '#70857C', 'outlineVariant': '#C0D3C9',
        'scrim': '#000000', 'inverseSurface': '#2B3630', 'inverseOnSurface': '#EAF5EF', 'inversePrimary': '#7CD9BC',
        'surfaceDim': '#D7E5DD', 'surfaceBright': '#F5FBF7', 'surfaceContainerLowest': '#FFFFFF',
        'surfaceContainerLow': '#EFF7F2', 'surfaceContainer': '#E9F3ED', 'surfaceContainerHigh': '#E3EFE8',
        'surfaceContainerHighest': '#DCE9E2',
    }
    dark_scheme = {
        'primary': '#7CD9BC', 'onPrimary': '#003829', 'primaryContainer': '#00513F', 'onPrimaryContainer': '#B8F0DE',
        'secondary': '#B5CCC1', 'onSecondary': '#21352D', 'secondaryContainer': '#374C43', 'onSecondaryContainer': '#D2E8DF',
        'tertiary': '#93CCF0', 'onTertiary': '#00344F', 'tertiaryContainer': '#1D4C69', 'onTertiaryContainer': '#C6E7FF',
        'error': '#FFB4AB', 'onError': '#690005', 'errorContainer': '#93000A', 'onErrorContainer': '#FFDAD6',
        'background': '#0F1512', 'onBackground': '#DDEAE3', 'surface': '#0F1512', 'onSurface': '#DDEAE3',
        'surfaceVariant': '#40534B', 'onSurfaceVariant': '#C0D3C9', 'outline': '#8A9F95', 'outlineVariant': '#40534B',
        'scrim': '#000000', 'inverseSurface': '#DDEAE3', 'inverseOnSurface': '#2B3630', 'inversePrimary': '#1F8A70',
        'surfaceDim': '#0F1512', 'surfaceBright': '#35413B', 'surfaceContainerLowest': '#0A0F0C',
        'surfaceContainerLow': '#17201C', 'surfaceContainer': '#1B2520', 'surfaceContainerHigh': '#25302A',
        'surfaceContainerHighest': '#303C35',
    }
    light = {
        'scheme': light_scheme,
        'extended': {
            'cardBackground': '#FFFFFF', 'cardBorder': '#D5E5DC', 'menuBackground': '#FAFFFC', 'dialogBackground': '#FFFFFF',
            'inputBackground': '#EDF7F1', 'inputBorder': '#CADED3', 'divider': '#D9E8E0', 'shadow': '#40122D24',
            'selected': '#D5F0E4', 'statusBar': '#F5FBF7', 'navigationBar': '#F5FBF7',
            'textPrimary': '#17201C', 'textSecondary': '#587067', 'textPlaceholder': '#93A89E',
            'inputText': '#17201C', 'timestampText': '#7E958B', 'specialText': '#1F6B57',
        },
        'bubbles': {
            'user': {'background': '#1F8A70', 'text': '#FFFFFF', 'border': '#17735D', 'borderWidthDp': 0,
                     'shadow': {'color': '#33122D24', 'elevationDp': 1}, 'cornerRadiusDp': 18, 'opacity': 1.0},
            'assistant': {'background': '#FFFFFF', 'text': '#17201C', 'border': '#D5E5DC', 'borderWidthDp': 1,
                          'shadow': {'color': '#1A122D24', 'elevationDp': 1}, 'cornerRadiusDp': 18, 'opacity': 1.0},
        },
        'reasoning': {'background': '#EAF6EF', 'text': '#456055', 'title': '#1F8A70',
                      'collapsedBackground': '#EAF6EF', 'expandedBackground': '#EAF6EF', 'border': '#CBE3D7',
                      'cornerRadiusDp': 14, 'opacity': 1.0},
        'code': {
            'background': '#F3FAF6', 'text': '#1D2B25', 'border': '#D3E5DC', 'headerBackground': '#E5F2EA',
            'syntax': {'keyword': '#0B7A67', 'string': '#477A2E', 'number': '#B45309', 'comment': '#8AA096',
                       'function': '#2C6DAB', 'operator': '#435E53', 'punctuation': '#52685E', 'className': '#8A5A10',
                       'property': '#1F6B57', 'boolean': '#B45309', 'variable': '#1D2B25', 'tag': '#0B7A67',
                       'attrName': '#B45309', 'attrValue': '#477A2E', 'fallback': '#1D2B25'},
        },
        'quote': {'background': '#EAF6EF', 'border': '#1F8A70', 'text': '#456055'},
        'toolCall': {'background': '#EAF6EF', 'text': '#2B4037', 'border': '#CBE3D7',
                     'running': '#1F8A70', 'success': '#3E7B45', 'error': '#BA1A1A'},
        'special': {'text': '#1F6B57', 'background': '#D9F2E7', 'border': '#A6DCC8'},
        'chatBackground': {'color': '#EEF9F2', 'image': 'backgrounds/mint-light.jpg', 'scale': 'crop',
                           'alignment': 'bottom', 'opacity': 1.0, 'overlayColor': '#1AF5FBF7', 'blurRadiusDp': 0},
    }
    dark = {
        'scheme': dark_scheme,
        'extended': {
            'cardBackground': '#1C2621', 'cardBorder': '#34453C', 'menuBackground': '#18211C', 'dialogBackground': '#1F2A24',
            'inputBackground': '#243029', 'inputBorder': '#3D5147', 'divider': '#2E3D35', 'shadow': '#80000000',
            'selected': '#2C5145', 'statusBar': '#0F1512', 'navigationBar': '#0F1512',
            'textPrimary': '#DDEAE3', 'textSecondary': '#A6BFB2', 'textPlaceholder': '#7A9286',
            'inputText': '#DDEAE3', 'timestampText': '#8CA397', 'specialText': '#8FE3C8',
        },
        'bubbles': {
            'user': {'background': '#7CD9BC', 'text': '#003829', 'border': '#7CD9BC', 'borderWidthDp': 0,
                     'shadow': {'color': '#33000000', 'elevationDp': 1}, 'cornerRadiusDp': 18, 'opacity': 1.0},
            'assistant': {'background': '#1E2A24', 'text': '#DDEAE3', 'border': '#3A5045', 'borderWidthDp': 1,
                          'shadow': {'color': '#4D000000', 'elevationDp': 1}, 'cornerRadiusDp': 18, 'opacity': 1.0},
        },
        'reasoning': {'background': '#18231D', 'text': '#B3CBBE', 'title': '#7CD9BC',
                      'collapsedBackground': '#18231D', 'expandedBackground': '#18231D', 'border': '#344A3F',
                      'cornerRadiusDp': 14, 'opacity': 1.0},
        'code': {
            'background': '#0C1411', 'text': '#DDEAE3', 'border': '#2E4037', 'headerBackground': '#16211C',
            'syntax': {'keyword': '#7CD9BC', 'string': '#B5D68F', 'number': '#FFC46B', 'comment': '#6F887D',
                       'function': '#93CCF0', 'operator': '#B5CCC1', 'punctuation': '#C0D3C9', 'className': '#FFD48A',
                       'property': '#8FE3C8', 'boolean': '#FFC46B', 'variable': '#DDEAE3', 'tag': '#7CD9BC',
                       'attrName': '#FFC46B', 'attrValue': '#B5D68F', 'fallback': '#DDEAE3'},
        },
        'quote': {'background': '#18231D', 'border': '#7CD9BC', 'text': '#B3CBBE'},
        'toolCall': {'background': '#18231D', 'text': '#C0D6C9', 'border': '#344A3F',
                     'running': '#7CD9BC', 'success': '#9BCB8A', 'error': '#FFB4AB'},
        'special': {'text': '#A9EFD9', 'background': '#203B31', 'border': '#3F6B5A'},
        'chatBackground': {'color': '#0F1512', 'image': 'backgrounds/mint-dark.jpg', 'scale': 'crop',
                           'alignment': 'bottom', 'opacity': 1.0, 'overlayColor': '#33000000', 'blurRadiusDp': 0},
    }
    return {
        'id': 'com.watermelonchat.demo.mint',
        'slug': 'mint-morning',
        'name': '薄荷晨露',
        'tagline': 'Mint Morning · 清透的薄荷绿，像早晨第一口凉风',
        'version': '1.0.0',
        'author': '馨馨',
        'description': '轻量示例主题：薄荷绿配色与留白气泡、柔和晨露背景与叶片插图；不携带自定义字体，验证字体为可选资源时的默认回退。',
        'license': 'Theme artwork & config: MIT (WatermelonChat demo). No bundled fonts (uses app default typography).',
        'appearance': 'auto',
        'tokens': {'light': light, 'dark': dark},
        'preview_bg': [(0.0, '#F4FBF7'), (0.55, '#DDF3E8'), (1.0, '#C6EBDD')],
        'typography': None,
        'illustrations': {'emptyState': 'illustrations/empty-state.png', 'loading': 'illustrations/loading.gif'},
        'shapes': {'cornerSmallDp': 10, 'cornerMediumDp': 16, 'cornerLargeDp': 24},
        'motif': 'mint',
        'palette': {'primary': '#1F8A70', 'primary_container': '#B8F0DE', 'tertiary': '#3E6B8A', 'ink': '#00382B'},
    }


# ---------------------------------------------------------------------------
# ZIP assembly
# ---------------------------------------------------------------------------

def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def build_theme_zip(theme: Dict[str, Any], out_dir: Path) -> Path:
    work = out_dir / '.work' / theme['id']
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)

    resources: List[Tuple[str, str, str, bytes]] = []  # path, type, role, data

    def add(path: str, kind: str, role: str, data: bytes) -> None:
        target = work / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        resources.append((path, kind, role, data))

    # preview poster
    preview = draw_preview(theme)
    preview_bytes = io.BytesIO()
    preview.save(preview_bytes, format='PNG', optimize=True)
    add('preview.png', 'image', 'preview', preview_bytes.getvalue())
    (out_dir / 'previews').mkdir(parents=True, exist_ok=True)
    (out_dir / 'previews' / f"{theme['slug']}-preview.png").write_bytes(preview_bytes.getvalue())

    # backgrounds
    if theme['motif'] == 'sunset':
        light_bg = draw_sunset_bg(False)
        dark_bg = draw_sunset_bg(True)
    else:
        light_bg = draw_mint_bg(False)
        dark_bg = draw_mint_bg(True)
    for name, img in (('light', light_bg), ('dark', dark_bg)):
        buf = io.BytesIO()
        img.save(buf, format='JPEG', quality=88, optimize=True, progressive=True)
        add(f'backgrounds/{theme["motif"]}-{name}.jpg', 'image', f'chatBackground.{name}', buf.getvalue())

    # illustrations
    empty = draw_empty_state(theme['palette'], theme['motif'])
    buf = io.BytesIO()
    empty.save(buf, format='PNG', optimize=True)
    add('illustrations/empty-state.png', 'image', 'illustration.emptyState', buf.getvalue())
    add('illustrations/loading.gif', 'image', 'illustration.loading', draw_loading_gif(theme['palette'], theme['motif']))

    # fonts (optional)
    if theme.get('typography'):
        for path, role in (('fonts/ZCOOLXiaoWei-Regular.ttf', 'font.main'),
                           ('fonts/ZCOOLKuaiLe-Regular.ttf', 'font.secondary')):
            data = (FONTS / Path(path).name).read_bytes()
            add(path, 'font', role, data)

    # manifest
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

    # theme.json
    tokens = theme['tokens']
    theme_json: Dict[str, Any] = {
        'id': theme['id'],
        'name': theme['name'],
        'appearance': theme['appearance'],
        'shapes': theme['shapes'],
        'illustrations': theme['illustrations'],
        'colors': {'light': tokens['light']['scheme'], 'dark': tokens['dark']['scheme']},
    }
    for group in ('extended', 'bubbles', 'reasoning', 'code', 'quote', 'toolCall', 'special', 'chatBackground'):
        theme_json[group] = {'light': tokens['light'][group], 'dark': tokens['dark'][group]}
    if theme.get('typography'):
        theme_json['typography'] = theme['typography']
    (work / 'theme.json').write_text(json.dumps(theme_json, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    # deterministic zip (manifest/theme first, then sorted resources)
    entries = ['manifest.json', 'theme.json'] + sorted(path for path, _, _, _ in resources)
    out_dir.mkdir(parents=True, exist_ok=True)
    out = out_dir / f"{theme['slug']}-{theme['version']}.zip"
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel in entries:
            info = zipfile.ZipInfo(rel, date_time=FIXED_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, (work / rel).read_bytes())
    out.write_bytes(buf.getvalue())
    print(f"built {out} size={out.stat().st_size} sha256={hashlib.sha256(out.read_bytes()).hexdigest()}")
    return out


def main() -> None:
    parser = argparse.ArgumentParser(description='Build WatermelonChatTheme v2 demo packages')
    parser.add_argument('--out', type=Path, default=DEFAULT_OUT)
    args = parser.parse_args()
    out_dir: Path = args.out
    out_dir.mkdir(parents=True, exist_ok=True)

    if not FONT_MAIN.is_file() or not FONT_SECONDARY.is_file():
        raise SystemExit(f'Missing OFL fonts in {FONTS}; expected ZCOOLXiaoWei-Regular.ttf and ZCOOLKuaiLe-Regular.ttf')

    build_theme_zip(sunset_theme(), out_dir)
    build_theme_zip(mint_theme(), out_dir)

    # licences shipped next to the ZIPs
    lic_dir = out_dir / 'licenses'
    lic_dir.mkdir(parents=True, exist_ok=True)
    for src in sorted(LICENSES.glob('*-OFL.txt')):
        shutil.copyfile(src, lic_dir / src.name)
    print(f'licences copied to {lic_dir}')
    # intermediate staging files are not part of the deliverables
    shutil.rmtree(out_dir / '.work', ignore_errors=True)


if __name__ == '__main__':
    main()
