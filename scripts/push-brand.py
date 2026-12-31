#!/usr/bin/env python3
"""Sends an instance folder's brand (.instances/<slug>: application.properties' pta.brand.*, and brand/) to pta-tenant,
keeping the rest of the business as registered (name, hosts, offerings, currency, status: what the console edits).

  scripts/push-brand.py <instance folder> <pta-tenant URL> [--keep-languages] [--dry-run]

--keep-languages  the business's languages and default one as registered (the console edits them), not the folder's

e.g. with kubectl -n pta port-forward svc/pta-tenant 18086:8080 running:
  scripts/push-brand.py .instances/<slug> http://localhost:18086
pta-tenant asks who calls: PTA_CALLER_KEY, the console's (that of the Secret pta-admin-portal-zitadel); needless in
development.
The mapping of pta.brand.* is pta-tenant's InstanceImporter's."""
import json, os, pathlib, sys, urllib.request

def properties(path):
    """Java .properties, as InstanceImporter reads them (UTF-8; comments, key=value; no line continuations used)."""
    p = {}
    for line in path.read_text(encoding='utf-8').splitlines():
        line = line.strip()
        if not line or line[0] in '#!':
            continue
        key, _, value = line.partition('=')
        p[key.strip()] = value.strip()
    return p

def listed(p, key):
    return [s.strip() for s in p.get(key, '').split(',') if s.strip()]

def by_language(p, prefix):
    return {k[len(prefix):]: v for k, v in p.items() if k.startswith(prefix) and v}

def blank_to_none(v):
    return v if v else None

def brand(p):
    seconds = p.get('pta.brand.banner-seconds')
    return {
        'tagline': by_language(p, 'pta.brand.tagline.'),
        'subline': by_language(p, 'pta.brand.subline.'),
        'defaultLanguage': blank_to_none(p.get('pta.brand.default-language')),
        'languages': listed(p, 'pta.brand.languages') or None,
        'contact': {k: blank_to_none(p.get('pta.brand.contact.' + k)) for k in ('place', 'address', 'email', 'phone')},
        'links': dict(sorted(by_language(p, 'pta.brand.links.').items())),
        'bannerSeconds': int(seconds) if seconds else None,
        'bannerPositions': listed(p, 'pta.brand.banner-positions'),
    }

def call(method, url, body=None, content_type=None):
    req = urllib.request.Request(url, data=body, method=method)
    if os.environ.get('PTA_CALLER_KEY'):
        req.add_header('X-PTA-Caller', 'pta-admin-portal')
        req.add_header('X-PTA-Caller-Key', os.environ['PTA_CALLER_KEY'])
    if content_type:
        req.add_header('Content-Type', content_type)
    with urllib.request.urlopen(req, timeout=30) as res:
        return res.status, res.read()

def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    dry = '--dry-run' in sys.argv
    keep_languages = '--keep-languages' in sys.argv
    if len(args) != 2:
        sys.exit(__doc__)
    folder, base = pathlib.Path(args[0]), args[1].rstrip('/')
    p = properties(folder / 'application.properties')
    slug = p.get('pta.tenant', folder.name).strip()
    _, current = call('GET', f'{base}/tenants/{slug}')
    tenant = json.loads(current)
    before = tenant.get('brand')
    tenant['brand'] = brand(p)
    if keep_languages and before:
        tenant['brand']['languages'] = before.get('languages')
        tenant['brand']['defaultLanguage'] = before.get('defaultLanguage')
    files = sorted(f for f in (folder / 'brand').iterdir() if f.is_file()) if (folder / 'brand').is_dir() else []
    print(f'{slug}: brand {json.dumps(before, ensure_ascii=False)}')
    print(f'{" " * len(slug)}  →     {json.dumps(tenant["brand"], ensure_ascii=False)}')
    print(f'kept: name {tenant.get("name")!r}, hosts {[h["host"] for h in tenant.get("hosts", [])]}, '
          f'offerings {tenant.get("offerings")}, currency {tenant.get("currency")}, status {tenant.get("status")}')
    print('files: ' + ', '.join(f'{f.name} ({f.stat().st_size} B)' for f in files))
    if dry:
        print('dry run: nothing sent')
        return
    status, _ = call('PUT', f'{base}/tenants/{slug}', json.dumps(tenant).encode(), 'application/json')
    print(f'PUT /tenants/{slug}: {status}')
    for f in files:
        status, _ = call('PUT', f'{base}/tenants/{slug}/assets/{f.name}', f.read_bytes(), 'application/octet-stream')
        print(f'PUT /tenants/{slug}/assets/{f.name}: {status}')

if __name__ == '__main__':
    main()
