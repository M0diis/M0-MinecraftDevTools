"""Lists every distinct missing symbol of a probe log with a count and one example source line.

Usage: python symbols.py <log> [min-count]
"""
import collections
import re
import sys

log = open(sys.argv[1], encoding='utf-8', errors='replace').read().split('\n')
min_count = int(sys.argv[2]) if len(sys.argv) > 2 else 1
counts = collections.Counter()
example = {}
files = collections.defaultdict(set)
for i, line in enumerate(log):
    m = re.match(r'(?:.*?)([A-Za-z]:[^:]*\.java):(\d+): error: (.*)', line)
    if not m:
        continue
    msg = m.group(3)
    src = log[i + 1].strip() if i + 1 < len(log) else ''
    if msg.startswith('cannot find symbol'):
        sym = ''
        loc = ''
        for x in log[i + 2:i + 7]:
            x = x.strip()
            if x.startswith('symbol:'):
                sym = x[len('symbol:'):].strip()
            if x.startswith('location:'):
                loc = x[len('location:'):].strip()
        key = sym + '  @ ' + loc[:60]
    else:
        key = msg[:110]
    counts[key] += 1
    example.setdefault(key, src[:130])
    files[key].add(m.group(1).split('/')[-1].split(chr(92))[-1])
for key, c in counts.most_common():
    if c < min_count:
        continue
    print(f'{c:5d}  {key}\n         e.g. {example[key]}   [{len(files[key])} files]')
