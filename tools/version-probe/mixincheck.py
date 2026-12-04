"""Checks the generated mixins of a version project against the game jar, without starting the game.

For every mixin it verifies that the target class exists and that every method named by an injector annotation is
declared in it (descriptors are only checked by name). Mixins whose target is not found are listed as well.

Usage: python mixincheck.py <generated java dir> <game jar>
"""
import os
import re
import subprocess
import sys

root, jar = sys.argv[1], sys.argv[2]
cache = {}


def split_params(text, named=False):
    out, depth, cur = [], 0, ''
    for ch in text:
        if ch == '<':
            depth += 1
        elif ch == '>':
            depth -= 1
        if ch == ',' and depth == 0:
            out.append(cur.strip())
            cur = ''
        else:
            cur += ch
    if cur.strip():
        out.append(cur.strip())
    return [simple(x, named) for x in out]


def simple(t, named=False):
    t = re.sub(r'<.*>', '', t.strip())
    if named:
        t = re.sub(r'\s+[\w$]+$', '', t)
    t = re.sub(r'@\w+(\([^)]*\))?\s*', '', t)
    t = t.split()[-1] if t.split() else t
    return t.split('.')[-1].split('$')[-1]


def members(cls):
    if cls in cache:
        return cache[cls]
    out = None
    parts = cls.split('.')
    # a nested class is written with dots in the source and with $ in the jar
    for i in range(len(parts), 0, -1):
        name = '.'.join(parts[:i]) + ('$' + '$'.join(parts[i:]) if i < len(parts) else '')
        out = subprocess.run(['javap', '-private', '-cp', jar, name], capture_output=True, text=True)
        if out.returncode == 0:
            break
    if out is None or out.returncode != 0:
        cache[cls] = None
        return None
    names = set()
    sigs = cache.setdefault('sigs:' + cls, {})
    for line in out.stdout.split('\n'):
        ms = re.search(r'([\w$]+)\((.*)\)(?: throws [\w., $]+)?;', line)
        if ms:
            sigs.setdefault(ms.group(1), []).append(split_params(ms.group(2)))
        m = re.search(r'([\w$]+|<init>|<clinit>)\(', line)
        if m:
            names.add(m.group(1))
        if '(' not in line and ';' in line:
            m = re.search(r'([\w$]+);', line)
            if m:
                names.add(m.group(1))
        if re.match(r'\s+(?:static )?\{\};', line):
            names.add('<clinit>')
    # constructors are printed with the class name
    short = cls.split('.')[-1].split('$')[-1]
    if short in names:
        names.add('<init>')
    cache[cls] = names
    return names


INJECTORS = ('Inject', 'Redirect', 'ModifyVariable', 'ModifyArg', 'ModifyArgs', 'ModifyConstant',
             'ModifyExpressionValue', 'WrapOperation', 'WrapWithCondition', 'WrapMethod', 'ModifyReturnValue',
             'Invoker', 'Accessor', 'Shadow')
bad = 0
total = 0
for d, _, files in os.walk(root):
    if os.sep + 'mixin' not in d and '/mixin' not in d:
        continue
    for f in files:
        if not f.endswith('.java'):
            continue
        src = open(os.path.join(d, f), encoding='utf-8').read()
        if '@Mixin' not in src:
            continue
        total += 1
        imports = dict((m.group(2), m.group(1) + '.' + m.group(2)) for m in re.finditer(r'import ([\w.]+)\.(\w+);', src))
        pkg = re.search(r'package ([\w.]+);', src).group(1)
        mm = re.search(r'@Mixin\(([^)]*)\)', src)
        arg = mm.group(1)
        targets = []
        for t in re.findall(r'([\w.]+)\.class', arg):
            first = t.split('.')[0]
            if first in imports:
                targets.append(imports[first] + t[len(first):])
            else:
                targets.append(t if '.' in t and first[0].islower() else pkg + '.' + t)
        for t in re.findall(r'"([\w.$/]+)"', arg):
            targets.append(t.replace('/', '.'))
        if not targets:
            print('?? no target parsed:', f)
            continue
        for t in targets:
            m = members(t)
            if m is None:
                print(f'MISSING CLASS  {f}: {t}')
                bad += 1
                continue
            for ann in re.finditer(r'@(' + '|'.join(INJECTORS) + r')\((.*?)\)\s*(?:\n|\r|\s)*(?:@\w+(?:\([^)]*\))?\s*)*(?:private|public|protected|static|abstract|final|\s)*[\w<>\[\],.? ]+\s+([\w$]+)\s*\(', src, re.S):
                kind, body, meth = ann.group(1), ann.group(2), ann.group(3)
                names = re.findall(r'method\s*=\s*(\{[^}]*\}|"[^"]*")', body)
                if kind in ('Invoker', 'Accessor', 'Shadow') and not names:
                    v = re.match(r'\s*"([^"]+)"', body)
                    names = ['"' + v.group(1) + '"'] if v else []
                handler = re.search(re.escape(meth) + r'\s*\((.*?)\)\s*\{', src[ann.start():], re.S)
                hp = split_params(handler.group(1), True) if handler else []
                while hp and hp[-1].startswith('CallbackInfo'):
                    hp.pop()
                for n in names:
                    for one in re.findall(r'"([^"]+)"', n):
                        name = one.split('(')[0]
                        if kind == 'Inject' and hp and '(' not in one and name in m:
                            options = cache.get('sigs:' + t, {}).get(name)
                            if options is None:
                                for i in range(len(t.split('.')), 0, -1):
                                    pass
                            if options and not any(o[:len(hp)] == hp or o == hp for o in options):
                                print(f'DESCRIPTOR     {f}: {name} wants {options} but handler takes {hp}')
                                bad += 1
                        if name and name not in m:
                            print(f'MISSING MEMBER {f}: {t}.{name}   (@{kind} {meth})')
                            bad += 1
print(f'{total} mixins checked, {bad} problems')
