#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""WatermelonChat 美化包基础自检（仅 Python 标准库，无需安装依赖）。

用法:
    python check_theme.py path/to/your-theme.zip

检查内容：ZIP 安全与大小限制、白名单目录/扩展名、manifest 必填字段/ID/作者/版本、
resources 声明与 bytes/sha256、preview、theme.json 的 id/素材引用等。
通过仅表示"基础标准自检无阻断错误"；颜色/数值等 token 的合法性最终以 App 导入时的中文
warning 为准（见指南 §8 / §9）。发布前请保证 App 导入为 0 warning，并完成真机验收。
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

MAX_ARCHIVE = 40 * 1024 * 1024
MAX_TOTAL = 80 * 1024 * 1024
MAX_ENTRIES = 200
MAX_JSON = 512 * 1024
MAX_FONT = 12 * 1024 * 1024
MAX_IMAGE = 8 * 1024 * 1024
IMAGE_EXT = {'png', 'jpg', 'jpeg', 'webp', 'gif'}
FONT_EXT = {'ttf', 'otf'}
ALLOWED_DIRS = {'fonts', 'backgrounds', 'illustrations', 'assets'}
ID_RE = re.compile(r'^[a-z0-9][a-z0-9._-]{1,63}$')
SEG_RE = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,80}$')
FORBIDDEN_AUTHORS = {'orangechat', 'orangechat demo'}
APP_VERSION = (2, 2, 11)

errors: list[str] = []
warnings: list[str] = []


def err(msg: str) -> None:
    errors.append(msg)


def warn(msg: str) -> None:
    warnings.append(msg)


def is_allowed_dir(path: str) -> bool:
    segs = path.rstrip('/').split('/')
    if len(segs) > 2 or any((not s or not SEG_RE.match(s)) for s in segs):
        return False
    return segs[0] in ALLOWED_DIRS


def is_allowed_file(path: str) -> bool:
    if path in ('manifest.json', 'theme.json'):
        return True
    segs = path.split('/')
    if len(segs) > 3 or any((not s or not SEG_RE.match(s)) for s in segs):
        return False
    ext = segs[-1].rsplit('.', 1)[-1].lower() if '.' in segs[-1] else ''
    top = segs[0]
    if len(segs) == 1:
        return top.startswith('preview.') and ext in IMAGE_EXT
    if top == 'fonts':
        return len(segs) == 2 and ext in FONT_EXT
    if top in ('backgrounds', 'illustrations', 'assets'):
        return (len(segs) == 2 or (len(segs) == 3 and top == 'assets')) and ext in IMAGE_EXT
    return False


def is_allowed_resource(path: str) -> bool:
    return is_allowed_file(path) and path not in ('manifest.json', 'theme.json')


def normalize_name(name: str) -> str:
    if not name or len(name) > 240:
        raise ValueError('条目名长度不合法（1..240）')
    if '\\' in name:
        raise ValueError(f'条目名含反斜杠（不允许）：{name}')
    if '\x00' in name or any(ord(ch) < 0x20 for ch in name):
        raise ValueError(f'条目名含控制字符：{name!r}')
    if name.startswith('/') or re.match(r'^[A-Za-z]:', name):
        raise ValueError(f'条目名不允许绝对路径：{name}')
    if any(ord(ch) > 127 for ch in name):
        raise ValueError(f'条目名含非 ASCII 字符（请用英文/数字文件名）：{name}')
    while name.startswith('./'):
        name = name[2:]
    pieces = name.split('/')
    if any(p in ('', '.', '..') for p in pieces):
        raise ValueError(f'条目名含非法路径段：{name}')
    return '/'.join(pieces)


def strict_json(raw: bytes, label: str):
    if raw.startswith(b'\xef\xbb\xbf'):
        err(f'{label} 不能以 BOM 开头')
        return None
    try:
        text = raw.decode('utf-8')
    except UnicodeDecodeError:
        err(f'{label} 不是合法 UTF-8')
        return None

    def hook(pairs):
        out = {}
        for k, v in pairs:
            if k in out:
                raise ValueError(f'重复键: {k}')
            out[k] = v
        return out

    try:
        return json.loads(text, object_pairs_hook=hook)
    except Exception as ex:  # noqa: BLE001
        err(f'{label} 不是合法 JSON 或包含重复键/同级重复字段：{ex}')
        return None


def semver(value: str):
    if not isinstance(value, str):
        return None
    cleaned = value.strip().removeprefix('v').split('-', 1)[0].split('+', 1)[0]
    parts = cleaned.split('.')
    if not parts or len(parts) > 3:
        return None
    nums = []
    for p in parts:
        if not p.isdigit():
            return None
        nums.append(int(p))
    return tuple(nums + [0] * (3 - len(nums)))


def main() -> int:
    if len(sys.argv) != 2:
        print('用法: python check_theme.py path/to/your-theme.zip')
        return 2
    zp = Path(sys.argv[1])
    if not zp.is_file():
        print(f'找不到文件: {zp}')
        return 2
    if zp.stat().st_size > MAX_ARCHIVE:
        err(f'ZIP 超过 40 MB 上限（实际 {zp.stat().st_size} 字节）')
    try:
        zf = zipfile.ZipFile(zp)
    except Exception as ex:  # noqa: BLE001
        print(f'不是合法 ZIP: {ex}')
        return 2

    with zf:
        infos = zf.infolist()
        if len(infos) > MAX_ENTRIES:
            err(f'ZIP 条目数 {len(infos)} 超过 200 上限')
        files: dict[str, zipfile.ZipInfo] = {}
        total = 0
        for info in infos:
            try:
                name = normalize_name(info.filename)
            except ValueError as ex:
                err(str(ex))
                continue
            if info.flag_bits & 0x1:
                err(f'不允许加密条目：{name}')
                continue
            if info.is_dir():
                if not is_allowed_dir(name):
                    err(f'不允许的目录：{name}')
                continue
            if not is_allowed_file(name):
                err(f'文件不在白名单路径/类型内：{name}')
                continue
            if name in files:
                err(f'重复条目：{name}')
                continue
            ext = name.rsplit('.', 1)[-1].lower() if '.' in name.split('/')[-1] else ''
            limit = MAX_JSON if name in ('manifest.json', 'theme.json') else (MAX_FONT if ext in FONT_EXT else MAX_IMAGE)
            if info.file_size > limit:
                err(f'条目过大：{name}（上限 {limit // 1024} KB）')
                continue
            files[name] = info

        data: dict[str, bytes] = {}
        for name, info in files.items():
            try:
                raw = zf.read(info)
            except Exception as ex:  # noqa: BLE001
                err(f'无法读取条目 {name}: {ex}')
                continue
            ext = name.rsplit('.', 1)[-1].lower() if '.' in name.split('/')[-1] else ''
            limit = MAX_JSON if name in ('manifest.json', 'theme.json') else (MAX_FONT if ext in FONT_EXT else MAX_IMAGE)
            if len(raw) > limit:
                err(f'条目解压后过大：{name}（上限 {limit // 1024} KB）')
                continue
            total += len(raw)
            data[name] = raw
        if total > MAX_TOTAL:
            err(f'解压总大小超过 80 MB（实际 {total} 字节）')

    for required in ('manifest.json', 'theme.json'):
        if required not in data:
            err(f'ZIP 根目录缺少必需文件：{required}（注意不要把包再套一层文件夹）')
    if errors and ('manifest.json' not in data or 'theme.json' not in data):
        return report()

    manifest = strict_json(data['manifest.json'], 'manifest.json')
    if not isinstance(manifest, dict):
        if manifest is not None:
            err('manifest.json 顶层必须是 JSON 对象')
        return report()
    theme = strict_json(data['theme.json'], 'theme.json')
    if not isinstance(theme, dict):
        if theme is not None:
            err('theme.json 顶层必须是 JSON 对象')
        return report()

    # ---------- manifest ----------
    for key in ('format', 'schemaVersion', 'id', 'name', 'version'):
        if key not in manifest:
            err(f'manifest.json 缺少必填字段：{key}')
    fmt = manifest.get('format')
    if fmt != 'watermelonchat-theme':
        if fmt == 'orangechat-theme':
            err('新包 format 必须为 watermelonchat-theme（orangechat-theme 只用于读取旧包）')
        else:
            err(f'format 必须为 watermelonchat-theme（实际 {fmt!r}）')
    schema = manifest.get('schemaVersion')
    if not isinstance(schema, int) or isinstance(schema, bool) or schema != 2:
        err(f'schemaVersion 必须为整数 2（实际 {schema!r}）')
    tid = manifest.get('id')
    if not isinstance(tid, str) or not ID_RE.match(tid):
        err(f'主题 id 不合法（需匹配 [a-z0-9][a-z0-9._-]{{1,63}}）：{tid!r}')
    else:
        if tid == 'watermelonchat.default':
            err('主题 id 不能使用保留名 watermelonchat.default')
        if 'orangechat' in tid.lower():
            err('新主题 id 不得包含 orangechat（请改用 watermelonchat 或自己的命名空间）')
        if tid.startswith('com.watermelonchat.demo.'):
            warn('id 使用了官方演示命名空间 com.watermelonchat.demo.*；自己的新主题建议用独立命名空间')
    name = manifest.get('name')
    if not isinstance(name, str) or not (1 <= len(name) <= 80) or not name.strip():
        err('manifest.name 必须是 1..80 字符的非空字符串')
    version = manifest.get('version')
    if not isinstance(version, str) or not (1 <= len(version) <= 40) or not version.strip():
        err('manifest.version 必须是 1..40 字符的非空字符串')
    elif not re.match(r'^[vV]?\d+(\.\d+){0,2}([-+].*)?$', version):
        warn(f'manifest.version 建议使用 semver（如 1.0.0），当前为 {version!r}')
    author = manifest.get('author')
    if not isinstance(author, str) or not (1 <= len(author.strip()) <= 80):
        err(f'manifest.author 必须是 1..80 字符的非空字符串（当前 {author!r}）')
    elif author.strip().lower() in FORBIDDEN_AUTHORS:
        err(f'manifest.author 不得使用 OrangeChat / OrangeChat Demo 等占位名（当前 {author!r}）')
    desc = manifest.get('description')
    if not isinstance(desc, str) or not desc.strip():
        err('manifest.description 必填（建议写清主题特色，≤500 字符）')
    elif len(desc) > 500:
        err(f'manifest.description 超过 500 字符（会被 App 置空）')
    lic = manifest.get('license')
    if not isinstance(lic, str) or not lic.strip():
        err('manifest.license 必填（写明主题配置/素材/字体许可，≤300 字符）')
    elif len(lic) > 300:
        err('manifest.license 超过 300 字符（会被 App 置空）')

    compat = manifest.get('compatibility')
    if compat is not None and not isinstance(compat, dict):
        err('compatibility 必须是对象')
    elif isinstance(compat, dict):
        lo = semver(compat.get('minAppVersion')) if compat.get('minAppVersion') is not None else None
        hi = semver(compat.get('maxAppVersion')) if compat.get('maxAppVersion') is not None else None
        for key in ('minAppVersion', 'maxAppVersion'):
            if compat.get(key) is not None and semver(compat[key]) is None:
                err(f'compatibility.{key} 不是合法版本号：{compat[key]!r}')
        if lo is not None and APP_VERSION < lo:
            err(f'compatibility.minAppVersion={compat["minAppVersion"]} 高于当前 2.2.11，将无法安装')
        if hi is not None and APP_VERSION > hi:
            err(f'compatibility.maxAppVersion={compat["maxAppVersion"]} 低于当前 2.2.11，将无法安装')

    declared: dict[str, dict] = {}
    resources = manifest.get('resources')
    if resources is None:
        resources = []
    if not isinstance(resources, list):
        err('manifest.resources 必须是数组')
        resources = []
    for idx, res in enumerate(resources):
        if not isinstance(res, dict):
            err(f'manifest.resources[{idx}] 不是对象')
            continue
        path = res.get('path')
        if not isinstance(path, str) or not is_allowed_resource(path):
            err(f'manifest.resources[{idx}].path 不在白名单内：{path!r}')
            continue
        if path in declared:
            err(f'manifest.resources 重复声明：{path}')
            continue
        if path not in data:
            err(f'manifest.resources 声明的文件不存在：{path}')
            continue
        declared[path] = res
        raw = data[path]
        if not isinstance(res.get('bytes'), int) or isinstance(res.get('bytes'), bool):
            err(f'resources[{path}].bytes 必填且必须为整数（标准要求声明字节数）')
        elif res['bytes'] != len(raw):
            err(f'resources[{path}].bytes 不符：声明 {res["bytes"]}，实际 {len(raw)}（请运行 rehash_resources.py）')
        sha = res.get('sha256')
        if not isinstance(sha, str) or not re.match(r'^[0-9a-f]{64}$', sha):
            err(f'resources[{path}].sha256 必填且须为 64 位小写十六进制（请运行 rehash_resources.py）')
        elif sha != hashlib.sha256(raw).hexdigest():
            err(f'resources[{path}].sha256 不匹配实际文件（请运行 rehash_resources.py）')

    preview = manifest.get('preview')
    if not isinstance(preview, str) or not preview.strip():
        err('manifest.preview 必填（发布交付标准要求提供预览图，如 preview.png）')
    else:
        if not preview.startswith('preview.') or preview.rsplit('.', 1)[-1].lower() not in IMAGE_EXT:
            err(f'manifest.preview 必须指向根目录的 preview.png/jpg/jpeg/webp/gif（当前 {preview!r}）')
        elif preview not in data:
            err(f'manifest.preview 指向的文件不存在：{preview}')
        else:
            if preview not in declared:
                err(f'manifest.preview 必须在 manifest.resources 中声明（path={preview}, role=preview）')
            else:
                role = declared[preview].get('role')
                if role != 'preview':
                    err(f'resources[{preview}].role 应为 preview（当前 {role!r}）')

    extra = sorted(set(data) - set(declared) - {'manifest.json', 'theme.json'})
    if extra:
        warn(f'以下文件未在 manifest.resources 声明（App 会忽略并给 warning，发布前应删除或声明）：{", ".join(extra)}')

    # ---------- theme.json 基础检查 ----------
    if 'id' in theme and theme.get('id') != tid:
        err(f'theme.json 的 id（{theme.get("id")!r}）与 manifest.json（{tid!r}）不一致')
    if 'name' in theme and (not isinstance(theme['name'], str) or len(theme['name']) > 80):
        warn('theme.json.name 超过 80 字符或不合法，将回退 manifest.name')
    if 'appearance' in theme and theme.get('appearance') not in ('auto', 'light', 'dark'):
        warn(f'theme.json.appearance 取值不合法（实际 {theme.get("appearance")!r}），App 将回退 auto')

    def check_asset_ref(label: str, ref, kind: str) -> None:
        if ref is None or ref == '':
            return
        if not isinstance(ref, str):
            err(f'{label} 必须是字符串路径')
            return
        ok = False
        if is_allowed_resource(ref) and ref in declared and ref in data:
            ok = True
        if not ok:
            err(f'{label} 引用了未声明/不存在/不允许的素材：{ref}')
            return
        ext = ref.rsplit('.', 1)[-1].lower() if '.' in ref else ''
        if kind == 'font':
            if ext not in FONT_EXT or not ref.startswith('fonts/'):
                err(f'{label} 必须是 fonts/ 下的 .ttf/.otf 字体文件：{ref}')
        else:
            if ext not in IMAGE_EXT:
                err(f'{label} 必须是图片（png/jpg/jpeg/webp/gif）：{ref}')

    typo = theme.get('typography')
    if isinstance(typo, dict):
        for key in ('mainFont', 'secondaryFont'):
            check_asset_ref(f'typography.{key}', typo.get(key), 'font')
        scale = typo.get('scale', 1)
        if not isinstance(scale, (int, float)) or isinstance(scale, bool) or not (0.5 <= float(scale) <= 2.0):
            warn(f'typography.scale 超出 0.5..2.0（当前 {scale!r}），App 将回退 1.0')
    elif typo is not None:
        warn('typography 应为对象')
    ill = theme.get('illustrations')
    if isinstance(ill, dict):
        for key in ('emptyState', 'emptyChat', 'emptySearch', 'loading'):
            check_asset_ref(f'illustrations.{key}', ill.get(key), 'image')
    elif ill is not None:
        warn('illustrations 应为对象')
    bg = theme.get('chatBackground')
    if isinstance(bg, dict):
        modes = [bg['light'], bg['dark']] if isinstance(bg.get('light'), dict) or isinstance(bg.get('dark'), dict) else [bg]
        for i, mode in enumerate(modes):
            if isinstance(mode, dict) and mode.get('image'):
                check_asset_ref(f'chatBackground[{"light/dark" if len(modes) > 1 else i}].image', mode.get('image'), 'image')
    elif bg is not None:
        warn('chatBackground 应为对象')
    if not theme.get('colors'):
        warn('theme.json 没有 colors：将全部使用内置默认配色，通常不等于你的设计')
    if not theme.get('bubbles'):
        warn('theme.json 没有 bubbles：气泡将使用内置默认样式')

    return report()


def report() -> int:
    if warnings:
        print(f'建议（{len(warnings)} 条，不阻断导入，但发布前应尽量清零）：')
        for w in warnings:
            print('  [WARN]', w)
    if errors:
        print(f'未通过（{len(errors)} 个阻断错误）：')
        for e in errors:
            print('  [FAIL]', e)
        return 1
    print('基础自检通过：未发现结构性/格式/资源哈希错误。')
    print('提醒：仍须在 WatermelonChat 2.2.11+ 真机导入，确认 0 warning 并完成预览/应用验收。')
    return 0


if __name__ == '__main__':
    sys.exit(main())
