#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Build and audit the WorkBuddy-format WatermelonChat theme-author Skill ZIP.

Source: .codebuddy/skills/watermelonchat-theme-author/
Output: release/watermelonchat-theme-author-workbuddy-<version>.zip

WorkBuddy (open platform / marketplace) requirements enforced by this audit:
  * SKILL.md at the ZIP root (with scripts/, references/, assets/ as root-level dirs);
  * 8 required frontmatter fields: name, display_name, display_name_en, description,
    description_zh, description_en, version (3-part), author;
  * examples_zh / examples_en: at most 3 items each;
  * display_name <= 15 characters; SKILL.md body >= 200 characters;
  * ZIP <= 3 MB; no web links / protocol prefixes in any text file inside the package.

Usage:
    python tools/build_workbuddy_theme_author_skill.py
    python tools/build_workbuddy_theme_author_skill.py --check
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SKILL_NAME = 'watermelonchat-theme-author'
SRC = ROOT / '.codebuddy' / 'skills' / SKILL_NAME
FIXED_DATE = (2026, 1, 1, 0, 0, 0)
MAX_ZIP_BYTES = 3 * 1024 * 1024
REQUIRED = ['name', 'display_name', 'display_name_en', 'description', 'description_zh', 'description_en', 'version', 'author']
SKIP_DIRS = {'__pycache__', '.git', '.idea'}
SKIP_FILES = {'.DS_Store', 'Thumbs.db', '.gitignore', '.gitattributes'}
TEXT_EXT = {'.md', '.py', '.json', '.txt', '.yaml', '.yml', '.sh', '.ps1', '.js', '.ts', '.html', '.css', '.toml', '.ini', '.cfg', '.xml', '.csv'}


def parse_frontmatter(text: str) -> tuple[dict[str, str], list[str], str]:
    if not text.startswith('---\n'):
        raise SystemExit('SKILL.md 必须以 YAML frontmatter (---) 开头')
    end = text.find('\n---\n', 4)
    if end < 0:
        raise SystemExit('SKILL.md frontmatter 未闭合')
    fm = text[4:end]
    body = text[end + 5:]
    fields: dict[str, str] = {}
    examples: dict[str, list[str]] = {}
    for line in fm.splitlines():
        m = re.match(r'^([A-Za-z_][A-Za-z0-9_-]*):\s*(.*)$', line)
        if not m:
            continue
        key, raw = m.group(1), m.group(2).strip()
        if key in ('examples_zh', 'examples_en'):
            try:
                arr = json.loads(raw)
            except Exception as ex:  # noqa: BLE001
                raise SystemExit(f'frontmatter {key} 不是合法的单行 JSON 风格列表: {ex}')
            if not isinstance(arr, list) or not all(isinstance(x, str) for x in arr):
                raise SystemExit(f'frontmatter {key} 必须是字符串列表')
            examples[key] = arr
        else:
            if raw.startswith('"') and raw.endswith('"'):
                try:
                    raw = json.loads(raw)
                except Exception:  # noqa: BLE001
                    pass
            fields[key] = raw
    return fields, examples, body


def collect_files() -> list[Path]:
    files: list[Path] = []
    for p in sorted(SRC.rglob('*')):
        if not p.is_file():
            continue
        rel = p.relative_to(SRC)
        if any(part in SKIP_DIRS or part.startswith('.') for part in rel.parts):
            continue
        if p.name in SKIP_FILES or p.suffix == '.pyc':
            continue
        files.append(p)
    return files


def build_bytes() -> tuple[bytes, str, Path, int, str]:
    skill_md = SRC / 'SKILL.md'
    if not skill_md.is_file():
        raise SystemExit(f'缺少 {skill_md}')
    text = skill_md.read_text(encoding='utf-8')
    fields, examples, body = parse_frontmatter(text)

    errors: list[str] = []
    for key in REQUIRED:
        if not fields.get(key):
            errors.append(f'缺少必填 frontmatter 字段: {key}')
    version = fields.get('version', '')
    if not re.match(r'^\d+\.\d+\.\d+$', version):
        errors.append(f'version 必须是三段式 semver（如 1.0.0），当前: {version!r}')
    for key in ('examples_zh', 'examples_en'):
        arr = examples.get(key, [])
        if len(arr) > 3:
            errors.append(f'{key} 最多 3 条，当前 {len(arr)} 条')
        if not arr:
            errors.append(f'{key} 建议至少 1 条（当前为空）')
    dn = fields.get('display_name', '')
    if len(dn) > 15:
        errors.append(f'display_name 必须 ≤15 字符，当前 {len(dn)}: {dn!r}')
    if len(body.strip()) < 200:
        errors.append(f'SKILL.md 正文过短（{len(body.strip())} 字符，要求 ≥200）')

    # Root layout: only SKILL.md + allowed root-level directories.
    allowed_root_dirs = {'scripts', 'references', 'assets', 'templates'}
    for entry in sorted(SRC.iterdir()):
        if entry.name == 'SKILL.md':
            continue
        if entry.is_dir() and entry.name in allowed_root_dirs:
            continue
        errors.append(f'ZIP 根层出现非预期条目（仅允许 SKILL.md + {sorted(allowed_root_dirs)}）: {entry.name}')

    files = collect_files()
    if not any(p.name == 'SKILL.md' for p in files):
        errors.append('SKILL.md 未在包根层')

    # No external links / protocol prefixes anywhere in the package (text or binary).
    for p in files:
        raw = p.read_bytes()
        low = raw.lower()
        if b'http://' in low or b'https://' in low:
            errors.append(f'包内发现外链/协议头（WorkBuddy 市场会拒）: {p.relative_to(SRC)}')

    if errors:
        print('WorkBuddy 技能包审计失败：')
        for e in errors:
            print('  -', e)
        raise SystemExit(1)

    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for p in files:
            rel = p.relative_to(SRC).as_posix()
            info = zipfile.ZipInfo(rel, date_time=FIXED_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, p.read_bytes())
    raw = buf.getvalue()
    if len(raw) > MAX_ZIP_BYTES:
        raise SystemExit(f'ZIP {len(raw)} 字节超过 WorkBuddy 3 MB 上限')
    out = ROOT / 'release' / f'{SKILL_NAME}-workbuddy-{version}.zip'
    summary = (f'frontmatter OK | examples zh={len(examples.get("examples_zh", []))} en={len(examples.get("examples_en", []))} | '
               f'display_name={dn!r} | no external links | root SKILL.md | {len(files)} files')
    return raw, version, out, len(files), summary


def main() -> int:
    ap = argparse.ArgumentParser(description='Build/audit the WorkBuddy-format WatermelonChat theme-author Skill ZIP')
    ap.add_argument('--check', action='store_true', help='只校验现有发布 ZIP 是否与源目录一致，不写入')
    args = ap.parse_args()
    raw, version, out, count, summary = build_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    if args.check:
        if not out.is_file():
            raise SystemExit(f'缺少发布 ZIP: {out}')
        existing = out.read_bytes()
        ok = existing == raw
        print(('OK ' if ok else 'MISMATCH ') + f'{out.name} size={len(existing)} sha256={hashlib.sha256(existing).hexdigest()}')
        print(f'expected size={len(raw)} sha256={digest} files={count} version={version}')
        print('audit:', summary)
        return 0 if ok else 1
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(raw)
    print(f'built {out}')
    print(f'version={version} files={count} size={len(raw)} sha256={digest}')
    print('audit:', summary)
    return 0


if __name__ == '__main__':
    sys.exit(main())
