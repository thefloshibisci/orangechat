"""Build and audit the deterministic WatermelonChat theme-manager plugin ZIP.

The plugin is a normal WatermelonChat plugin ZIP: manifest.json at the root,
main.js as the QuickJS entry, and a WebView UI under ui/. It declares only
the `theme.manage` permission and no network hosts; all theme operations are
performed by the host via window.OrangeBridge.themes.* (ThemeWebBridge ->
OrangeThemeManager). This script is stdlib-only, never performs network
access and never executes plugin JavaScript.

Output:
  release/theme-manager-plugin/theme-manager-<version>.zip

Usage:
  python tools/build_theme_manager_plugin.py            # build + audit
  python tools/build_theme_manager_plugin.py --check    # audit existing ZIP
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
from typing import Dict, Sequence

ROOT = Path(__file__).resolve().parents[1]
PLUGIN = ROOT / 'plugins/theme-manager'
DEFAULT_OUTPUT = ROOT / 'release/theme-manager-plugin'

FIXED_DATE = (2026, 1, 1, 0, 0, 0)
MAX_ENTRY_BYTES = 512_000
MAX_TOTAL_BYTES = 1_500_000

EXPECTED_PLUGIN_ID = 'com.watermelonchat.theme.manager'
EXPECTED_PERMISSIONS = {'theme.manage'}
SEMVER_RE = re.compile(r'^\d+\.\d+\.\d+$')
PLUGIN_ID_RE = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$')

ENTRIES: Sequence[str] = (
    'manifest.json',
    'main.js',
    'README.md',
    'ui/index.html',
    'ui/styles.css',
    'ui/app.js',
)

REQUIRED_MANIFEST_KEYS = {
    'id', 'name', 'description', 'version', 'author', 'icon',
    'entry', 'permissions', 'allowedHosts', 'customPageWebView',
}

# The plugin talks only to the host bridge; it must never touch storage or the network directly.
FORBIDDEN_PATTERNS = (
    ('localStorage usage', re.compile(r'(?:window\.)?localStorage\s*[.\[]')),
    ('sessionStorage usage', re.compile(r'(?:window\.)?sessionStorage\s*[.\[]')),
    ('IndexedDB usage', re.compile(r'\bindexedDB\s*[.\[]')),
    ('fetch call', re.compile(r'\bfetch\s*\(')),
    ('XMLHttpRequest', re.compile(r'\bXMLHttpRequest\b')),
    ('WebSocket', re.compile(r'\bWebSocket\b')),
    ('sendBeacon', re.compile(r'\bsendBeacon\s*\(')),
    ('eval call', re.compile(r'\beval\s*\(')),
    ('hardcoded theme asset host outside bridge', re.compile(r'https?://(?!theme\.invalid/)')),
    ('direct filesystem path', re.compile(r'(?:filesDir|files\/themes|/data/data/)')),
)


def load_manifest() -> Dict:
    return json.loads((PLUGIN / 'manifest.json').read_text(encoding='utf-8'))


def audit_manifest(manifest: Dict, problems: list[str]) -> None:
    missing = REQUIRED_MANIFEST_KEYS - set(manifest)
    if missing:
        problems.append(f'manifest missing keys: {sorted(missing)}')
    extra = set(manifest) - REQUIRED_MANIFEST_KEYS
    if extra:
        problems.append(f'manifest has unexpected keys: {sorted(extra)}')
    if manifest.get('id') != EXPECTED_PLUGIN_ID:
        problems.append(f"unexpected plugin id: {manifest.get('id')}")
    if not PLUGIN_ID_RE.match(str(manifest.get('id', ''))):
        problems.append('invalid plugin id')
    if not SEMVER_RE.match(str(manifest.get('version', ''))):
        problems.append('version must be x.y.z')
    if manifest.get('entry') != 'main.js':
        problems.append('entry must be main.js')
    if set(manifest.get('permissions', [])) != EXPECTED_PERMISSIONS:
        problems.append(f"permissions must be exactly {sorted(EXPECTED_PERMISSIONS)}")
    if manifest.get('allowedHosts') != []:
        problems.append('allowedHosts must be [] (no QuickJS fetch; theme.manage WebView pages also block non-theme network subresources)')
    page = manifest.get('customPageWebView') or {}
    if page.get('entry') != 'ui/index.html':
        problems.append('customPageWebView.entry must be ui/index.html')
    for key in ('name', 'description', 'author', 'icon'):
        if not isinstance(manifest.get(key), str) or not manifest[key].strip():
            problems.append(f'manifest {key} must be a non-empty string')


def audit_sources(problems: list[str]) -> None:
    for rel in ENTRIES:
        path = PLUGIN / rel
        if not path.is_file():
            problems.append(f'missing source file: {rel}')
            continue
        size = path.stat().st_size
        if size > MAX_ENTRY_BYTES:
            problems.append(f'{rel} too large: {size} bytes')
    text_files = [PLUGIN / 'main.js', PLUGIN / 'ui/app.js', PLUGIN / 'ui/index.html', PLUGIN / 'ui/styles.css']
    for path in text_files:
        if not path.is_file():
            continue
        text = path.read_text(encoding='utf-8')
        for label, pattern in FORBIDDEN_PATTERNS:
            if pattern.search(text):
                problems.append(f'{path.relative_to(PLUGIN)}: forbidden {label}')
    main_js = (PLUGIN / 'main.js').read_text(encoding='utf-8') if (PLUGIN / 'main.js').is_file() else ''
    if 'THEME_MANAGER_PLUGIN' not in main_js or 'exports.THEME_MANAGER_PLUGIN' not in main_js:
        problems.append('main.js must export THEME_MANAGER_PLUGIN')
    app_js = (PLUGIN / 'ui/app.js').read_text(encoding='utf-8') if (PLUGIN / 'ui/app.js').is_file() else ''
    for method in ('list', 'preview', 'importZip', 'apply', 'remove', 'restoreDefault', 'previewZip'):
        if f"callBridge('{method}'" not in app_js:
            problems.append(f'ui/app.js never calls bridge method {method}')
    html = (PLUGIN / 'ui/index.html').read_text(encoding='utf-8') if (PLUGIN / 'ui/index.html').is_file() else ''
    for marker in ('pvChat', 'themeList', 'previewOverlay', 'dialogOverlay'):
        if marker not in html:
            problems.append(f'ui/index.html missing element id {marker}')
    for external in re.findall(r'(?:src|href)="(https?://[^"]+)"', html):
        problems.append(f'ui/index.html must not load external resource: {external}')


def build_zip(output_dir: Path) -> Path:
    manifest = load_manifest()
    problems: list[str] = []
    audit_manifest(manifest, problems)
    audit_sources(problems)
    if problems:
        for p in problems:
            print(f'[audit] {p}', file=sys.stderr)
        raise SystemExit('audit failed; refusing to build')

    version = manifest['version']
    out = output_dir / f'theme-manager-{version}.zip'
    output_dir.mkdir(parents=True, exist_ok=True)
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, 'w', zipfile.ZIP_DEFLATED) as zf:
        for rel in ENTRIES:
            data = (PLUGIN / rel).read_bytes()
            info = zipfile.ZipInfo(rel, date_time=FIXED_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, data)
    out.write_bytes(buffer.getvalue())
    print(f'built {out}')
    return out


def audit_zip(zip_path: Path) -> None:
    problems: list[str] = []
    if not zip_path.is_file():
        raise SystemExit(f'ZIP not found: {zip_path}')
    with zipfile.ZipFile(zip_path) as zf:
        names = zf.namelist()
        if sorted(names) != sorted(ENTRIES):
            problems.append(f'entries mismatch: {names}')
        total = 0
        for info in zf.infolist():
            if info.file_size > MAX_ENTRY_BYTES:
                problems.append(f'{info.filename} exceeds per-entry limit')
            total += info.file_size
            if info.filename.startswith('/') or '..' in Path(info.filename).parts or '\\' in info.filename:
                problems.append(f'unsafe ZIP entry name: {info.filename}')
        if total > MAX_TOTAL_BYTES:
            problems.append('total uncompressed size exceeds limit')
        manifest = json.loads(zf.read('manifest.json').decode('utf-8'))
        audit_manifest(manifest, problems)
        # ZIP 必须与仓库源文件逐字节一致（防止构建产物里混入未审计内容），并扫描全部文本条目。
        for rel in ENTRIES:
            if rel in names:
                data = zf.read(rel)
                src = PLUGIN / rel
                if not src.is_file() or src.read_bytes() != data:
                    problems.append(f'{rel}: ZIP content differs from source file')
        for rel in ('main.js', 'ui/app.js', 'ui/index.html', 'ui/styles.css'):
            if rel not in names:
                continue
            text = zf.read(rel).decode('utf-8')
            for label, pattern in FORBIDDEN_PATTERNS:
                if pattern.search(text):
                    problems.append(f'{rel}: forbidden {label}')
        app_js = zf.read('ui/app.js').decode('utf-8')
        # The JS wrapper names are list/preview/importZip/...; ensure every bridge wrapper exists in app.js.
        for method in ('list', 'preview', 'importZip', 'apply', 'remove', 'restoreDefault', 'previewZip'):
            if f"callBridge('{method}'" not in app_js:
                problems.append(f'ui/app.js never calls bridge method {method}')
    digest = hashlib.sha256(zip_path.read_bytes()).hexdigest()
    size = zip_path.stat().st_size
    if problems:
        for p in problems:
            print(f'[audit] {p}', file=sys.stderr)
        raise SystemExit('ZIP audit failed')
    print(f'OK {zip_path.name} size={size} sha256={digest}')
    print(f'entries={len(ENTRIES)} permissions={sorted(EXPECTED_PERMISSIONS)} id={EXPECTED_PLUGIN_ID}')


def main() -> None:
    parser = argparse.ArgumentParser(description='Build/audit WatermelonChat theme-manager plugin ZIP')
    parser.add_argument('--check', action='store_true', help='audit an existing ZIP only')
    parser.add_argument('--output-dir', type=Path, default=DEFAULT_OUTPUT)
    args = parser.parse_args()
    if args.check:
        version = load_manifest()['version']
        audit_zip(args.output_dir / f'theme-manager-{version}.zip')
    else:
        out = build_zip(args.output_dir)
        audit_zip(out)


if __name__ == '__main__':
    main()
