import re, sys, collections

log = open(sys.argv[1], encoding='utf-8', errors='replace').read().split('\n')
BS = chr(92)
d = collections.defaultdict(list)
for i, l in enumerate(log):
    m = re.match(r'.*?[/\\]probe-src[/\\](\w+)[/\\](.*\.java):(\d+): error: (.*)', l)
    if not m:
        continue
    sym = ''.join(x.strip() + ' ' for x in log[i + 1:i + 7] if 'symbol:' in x)[:70]
    name = m.group(1) + '/' + m.group(2).replace(BS, '/').replace('me/m0dii/', '')
    d[name].append(m.group(4)[:60] + ' ' + sym)
for f, v in sorted(d.items()):
    print(f.replace('.java', ''), len(v), '|', v[0][:110])
print(len(d), 'files', sum(len(v) for v in d.values()), 'errors')
