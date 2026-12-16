#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Build (and optionally audit) the deterministic WatermelonChat theme-author Agent Skill ZIP.

Source: .agents/skills/watermelonchat-theme-author/
Output: release/watermelonchat-theme-author-skill-<version>.zip
        (top-level folder `watermelonchat-theme-author/` inside, ready to unzip into a skills dir)

Usage:
    python tools/build_theme_author_skill.py
    python tools/build_theme_author_skill.py --check
"""
from __future__ import annotations

import argparse
import hashlib
import io
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SKILL_NAME = 'watermelonchat-theme-author'
SRC = ROOT / '.agents' / 'skills' / SKILL_NAME
FIXED_DATE = (2026, 1, 1, 0, 0, 0)
SKIP_DIRS = {'__pycache__', '.git', '.idea'}
SKIP_FILES = {'.DS_Store', 'Thumbs.db', '.gitignore', '.gitattributes'}


def build_bytes() -> tuple[bytes, str, Path, int]:
    version_file = SRC / 'VERSION'
    if not version_file.is_file():
        raise SystemExit(f'缺少 {version_file}')
    version = version_file.read_text(encoding='utf-8').strip()
    if not version:
        raise SystemExit('VERSION 为空')
    if not (SRC / 'SKILL.md').is_file():
        raise SystemExit(f'缺少 {SRC / "SKILL.md"}')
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
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for p in files:
            rel = p.relative_to(SRC).as_posix()
            info = zipfile.ZipInfo(f'{SKILL_NAME}/{rel}', date_time=FIXED_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, p.read_bytes())
    raw = buf.getvalue()
    out = ROOT / 'release' / f'{SKILL_NAME}-skill-{version}.zip'
    return raw, version, out, len(files)


def main() -> int:
    ap = argparse.ArgumentParser(description='Build/audit the WatermelonChat theme-author Agent Skill ZIP')
    ap.add_argument('--check', action='store_true', help='只校验现有发布 ZIP 是否与源目录一致，不写入')
    args = ap.parse_args()
    raw, version, out, count = build_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    if args.check:
        if not out.is_file():
            raise SystemExit(f'缺少发布 ZIP: {out}')
        existing = out.read_bytes()
        ok = existing == raw
        print(('OK ' if ok else 'MISMATCH ') + f'{out.name} size={len(existing)} sha256={hashlib.sha256(existing).hexdigest()}')
        print(f'expected size={len(raw)} sha256={digest} files={count} version={version}')
        return 0 if ok else 1
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(raw)
    print(f'built {out}')
    print(f'version={version} files={count} size={len(raw)} sha256={digest}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
