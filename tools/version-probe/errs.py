import re, sys, collections

log = open(sys.argv[1], encoding='utf-8', errors='replace').read().split('\n')
files = collections.Counter()
syms = collections.Counter()
pk = collections.Counter()
kinds = collections.Counter()
per_file_syms = collections.defaultdict(set)
n = 0
BS = chr(92)
for idx, l in enumerate(log):
    m = re.match(r'(?:.*?)([A-Za-z]:[^:]*\.java):(\d+): error: (.*)', l)
    if not m:
        continue
    n += 1
    f = m.group(1).replace(BS, '/')
    msg = m.group(3)
    files[f] += 1
    if msg.startswith('cannot find symbol'):
        kinds['cannot find symbol'] += 1
        s = [x for x in log[idx + 1:idx + 6] if 'symbol:' in x]
        if s:
            syms[s[0].strip()] += 1
            per_file_syms[f].add(s[0].strip())
    elif msg.startswith('package ') and 'does not exist' in msg:
        kinds['package missing'] += 1
        pk[msg] += 1
    else:
        kinds[msg[:50]] += 1

print('errors', n, 'in files', len(files))
print('kinds', kinds.most_common(8))
top = int(sys.argv[2]) if len(sys.argv) > 2 else 30
print('--- missing packages'); [print(' ', c, k) for k, c in pk.most_common(top)]
print('--- missing symbols'); [print(' ', c, k) for k, c in syms.most_common(top)]
layer = collections.Counter()
for f in files:
    if '/mixin/' in f:
        layer['mixin'] += 1
    elif '/core/src/' in f:
        layer['core'] += 1
    elif '/platform/src/' in f:
        layer['platform'] += 1
    else:
        layer['common(non-mixin)'] += 1
print('files with errors by layer', dict(layer))
