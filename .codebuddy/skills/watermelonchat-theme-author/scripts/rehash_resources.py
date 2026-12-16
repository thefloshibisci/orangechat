#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按实际文件重算主题目录中 manifest.resources 的 bytes 与 sha256。

用法（在主题工作目录，或把目录路径作为参数）:
    python rehash_resources.py
    python rehash_resources.py my-theme-folder

只更新 manifest.json 中已声明的 resources 的 bytes/sha256；如新增了素材文件，请先在
manifest.resources 里补充一条（path/type/role），再运行本脚本。若声明的文件不存在会报错退出。
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else '.').resolve()
    manifest_path = root / 'manifest.json'
    if not manifest_path.is_file():
        print(f'找不到 {manifest_path}')
        return 2
    try:
        manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
    except Exception as ex:  # noqa: BLE001
        print(f'manifest.json 不是合法 JSON: {ex}')
        return 2
    resources = manifest.get('resources')
    if not isinstance(resources, list):
        print('manifest.resources 不是数组')
        return 2

    changed = 0
    missing = []
    for res in resources:
        path = res.get('path') if isinstance(res, dict) else None
        if not isinstance(path, str) or not path:
            print('有一条 resources 缺少 path，已跳过')
            continue
        fp = root / path
        if not fp.is_file():
            missing.append(path)
            continue
        raw = fp.read_bytes()
        size = len(raw)
        sha = hashlib.sha256(raw).hexdigest()
        if res.get('bytes') != size:
            res['bytes'] = size
            changed += 1
        if res.get('sha256') != sha:
            res['sha256'] = sha
            changed += 1
    if missing:
        print('以下 resources 声明的文件不存在，未写入：')
        for p in missing:
            print('  -', p)
        return 1
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'已重算 {len(resources)} 个资源，更新 {changed} 个字段 → {manifest_path}')
    if changed == 0:
        print('（原本 bytes/sha256 已与实际文件一致）')
    return 0


if __name__ == '__main__':
    sys.exit(main())
