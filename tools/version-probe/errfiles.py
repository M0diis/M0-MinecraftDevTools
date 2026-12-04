"""One line per file with the distinct errors of a compile log of a generated version project.

Usage: python errfiles.py <log> [file-filter]
"""
import collections
import re
import sys

log = open(sys.argv[1], encoding='utf-8', errors='replace').read().split('\n')
flt = sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] != '-s' else ''
show = '-s' in sys.argv
seen = set()
out = collections.defaultdict(list)
for i, line in enumerate(log):
    m = re.match(r'.*?[/\\]generated[/\\](?:selftest-)?java[/\\](.*?\.java):(\d+): error: (.*)', line)
    if not m:
        continue
    key = (m.group(1), m.group(2), m.group(3))
    if key in seen:
        continue
    seen.add(key)
    sym = ''.join(x.strip()[7:].strip() + ' ' for x in log[i + 2:i + 6] if x.strip().startswith('symbol:'))
    name = m.group(1).replace('me/m0dii/', '').replace('.java', '')
    if flt and flt not in name:
        continue
    text = (' | ' + log[i + 1].strip()[:140]) if show else ''
    out[name].append(m.group(2) + ':' + (sym or m.group(3))[:70] + text)
for name, items in sorted(out.items()):
    print(name, '->', (chr(10) + '    ').join([''] + items) if show else ' ; '.join(items)[:260])
print(len(seen), 'distinct errors in', len(out), 'files')
