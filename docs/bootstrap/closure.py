import sys, glob, os, re, subprocess
outdir, arch = sys.argv[1], sys.argv[2]
roots = sys.argv[3].split(',')
pk = {}
for d in glob.glob(os.path.join(outdir, '*.deb')):
    b = os.path.basename(d)
    if not (b.endswith('_%s.deb' % arch) or b.endswith('_all.deb')): continue
    f = subprocess.run(['dpkg-deb', '-f', d, 'Package', 'Depends', 'Pre-Depends', 'Provides'], capture_output=True, text=True).stdout
    info = {}
    for line in f.splitlines():
        k, _, v = line.partition(':'); info[k.strip()] = v.strip()
    name = info['Package']
    deps = []
    for fld in ('Depends', 'Pre-Depends'):
        for alt in filter(None, (x.strip() for x in info.get(fld, '').split(','))):
            deps.append([re.split(r'[ (]', a.strip())[0] for a in alt.split('|')])
    pk[name] = (deps, [re.split(r'[ (]', p.strip())[0] for p in info.get('Provides', '').split(',') if p.strip()])
prov = {}
for n, (_, ps) in pk.items():
    for p in ps: prov.setdefault(p, n)
seen, stack, missing = set(), list(roots), set()
while stack:
    n = stack.pop()
    n = n if n in pk else prov.get(n, n)
    if n in seen: continue
    if n not in pk: missing.add(n); continue
    seen.add(n)
    for alts in pk[n][0]:
        pick = next((a for a in alts if a in pk or a in prov), alts[0])
        stack.append(pick)
print('\n'.join(sorted(seen)))
if missing: print('MISSING:', missing, file=sys.stderr)
