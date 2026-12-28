#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把主题工作目录打成 WatermelonChatTheme v2 ZIP（确定性打包，仅收录包内合法文件）。

用法:
    python pack_theme.py my-theme-folder

输出：在工作目录的上一级生成 <id最后一段>-<version>.zip。
说明：README.md、licenses/、previews/、源脚本/源图等文档类文件不会被打进 ZIP（这是正常的：
OFL 许可原文不能放进 ZIP，应随 ZIP 一起分发）。若工作目录中存在白名单之外、又不像文档的文件
（例如 fonts/x.txt、foo/bar.png），脚本会报错提示你移走它，避免带进坏文件。
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

SEG_RE = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,80}$')
IMAGE_EXT = {'png', 'jpg', 'jpeg', 'webp', 'gif'}
FONT_EXT = {'ttf', 'otf'}
IGNORE_TOP_DIRS = {'.git', '.idea', '.vscode', 'licenses', 'previews', '__MACOSX', 'node_modules'}
IGNORE_FILES = {'.DS_Store', 'Thumbs.db', '.gitignore', '.gitattributes'}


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


def ignored(rel: Path) -> bool:
    parts = rel.parts
    if not parts:
        return True
    if parts[0] in IGNORE_TOP_DIRS:
        return True
    if any(p.startswith('.') for p in parts):
        return True
    name = parts[-1]
    if name in IGNORE_FILES:
        return True
    # 文档/脚本/许可/源图等非包内文件：README、LICENSE*、*.md、*.txt、*.py、*.sh、*.ps1
    if len(parts) == 1 and (name.lower().startswith(('readme', 'license', 'changelog')) or name.lower().endswith(('.md', '.txt', '.py', '.sh', '.ps1', '.bak'))):
        return True
    return False


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else '.').resolve()
    if not (root / 'manifest.json').is_file() or not (root / 'theme.json').is_file():
        print('工作目录根下必须同时有 manifest.json 与 theme.json')
        return 2
    try:
        manifest = json.loads((root / 'manifest.json').read_text(encoding='utf-8'))
        json.loads((root / 'theme.json').read_text(encoding='utf-8'))
    except Exception as ex:  # noqa: BLE001
        print(f'JSON 解析失败: {ex}')
        return 2
    tid = str(manifest.get('id', ''))
    version = str(manifest.get('version', ''))
    if not tid or not version:
        print('manifest 缺少 id 或 version')
        return 2
    slug = tid.split('.')[-1]

    all_files = sorted(p for p in root.rglob('*') if p.is_file())
    package_files: list[str] = []
    bad: list[str] = []
    skipped: list[str] = []
    for p in all_files:
        rel = p.relative_to(root)
        rel_posix = rel.as_posix()
        if ignored(rel):
            skipped.append(rel_posix)
            continue
        if not is_allowed_file(rel_posix):
            bad.append(rel_posix)
            continue
        package_files.append(rel_posix)
    if bad:
        print('以下文件不符合主题包白名单（未打包）；请移出工作目录或放进允许的目录/扩展名：')
        for b in bad:
            print('  -', b)
        return 1
    package_files.sort(key=lambda x: (x not in ('manifest.json', 'theme.json'), x))

    out = root.parent / f'{slug}-{version}.zip'
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel in package_files:
            info = zipfile.ZipInfo(rel, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, (root / rel).read_bytes())
    raw = out.read_bytes()
    print(f'打包完成：{out}')
    print(f'大小 {len(raw)} 字节；SHA-256 {hashlib.sha256(raw).hexdigest()}')
    print(f'共 {len(package_files)} 个包内文件；忽略文档/许可/源文件 {len(skipped)} 个')
    if skipped:
        print('  （未打包，属正常，例如：' + ', '.join(skipped[:6]) + ('…' if len(skipped) > 6 else '') + '）')
    print('下一步：python check_theme.py ' + str(out))
    return 0


if __name__ == '__main__':
    sys.exit(main())
