#!/usr/bin/env python3
"""Write docs/FILE_MANIFEST.json (sha1 + size per file) and, given a baseline zip, list added/changed/removed files.
Usage: python3 tools/make_manifest.py [baseline.zip]"""
import hashlib, json, os, sys, zipfile
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SKIP = {'.gradle', 'build', '.git'}
cur = {}
for d, dirs, files in os.walk(root):
    dirs[:] = [x for x in dirs if x not in SKIP]
    for f in files:
        p = os.path.join(d, f); rel = os.path.relpath(p, root).replace(os.sep, '/')
        if rel == 'docs/FILE_MANIFEST.json': continue
        b = open(p, 'rb').read(); cur[rel] = {'sha1': hashlib.sha1(b).hexdigest(), 'size': len(b)}
out = {'files': cur, 'total_bytes': sum(v['size'] for v in cur.values()), 'count': len(cur)}
if len(sys.argv) > 1:
    old = {}
    with zipfile.ZipFile(sys.argv[1]) as z:
        for n in z.namelist():
            if n.endswith('/'): continue
            rel = n.split('/', 1)[1] if '/' in n and n.split('/', 1)[0] == 'TopzStudio' else n
            old[rel] = hashlib.sha1(z.read(n)).hexdigest()
    out['added'] = sorted(k for k in cur if k not in old)
    out['changed'] = sorted(k for k in cur if k in old and old[k] != cur[k]['sha1'])
    out['removed'] = sorted(k for k in old if k not in cur and k != 'docs/FILE_MANIFEST.json')
json.dump(out, open(os.path.join(root, 'docs', 'FILE_MANIFEST.json'), 'w'), indent=1)
print(out['count'], 'files', out['total_bytes'], 'bytes', {k: len(out[k]) for k in ('added', 'changed', 'removed') if k in out})
