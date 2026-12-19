#!/usr/bin/env python3
"""T01: dump invokes / const-strings / resource IDs for chosen class:method blocks."""
import re
import sys

base = '/home/kerze/SmartisanMusic/.harness/runs/run-20261219-netease-recovery-v1/T06/apk/'
want_classes = set(sys.argv[1].split(','))
method_prefixes = sys.argv[2].split(',') if len(sys.argv) > 2 else ['']

res = {}
for line in open(base + 'resources.txt', encoding='utf-8', errors='replace'):
    m = re.match(r'\s+resource (0x[0-9a-f]+) (\S+)', line)
    if m:
        res[int(m.group(1), 16)] = m.group(2)

inclass = None
cur_header = None
cur_method = None
printing = False
for line in open(base + 'dexdump-d.txt', encoding='utf-8', errors='replace'):
    m = re.match(r"  Class descriptor  : '(.+)'", line)
    if m:
        inclass = m.group(1) if m.group(1) in want_classes else None
        cur_method = None
        continue
    if not inclass:
        continue
    m = re.search(r'\|\[[0-9a-f]+\] ([A-Za-z0-9_$]+)\.([A-Za-z0-9_$<>]+):\(([^)]*\))', line)
    if m:
        # header line for a method body
        printing = any(m.group(2).startswith(p) for p in method_prefixes)
        cur_method = m.group(2) + '(' + m.group(3) + ')'
        if printing:
            print('\n===== %s.%s' % (m.group(1), cur_method))
        continue
    if not printing or cur_method is None:
        continue
    s = re.search(r'const-string(?:/jumbo)? [^,]+, "(.*)" // string@', line)
    if s:
        print('  S:' + s.group(1))
        continue
    r = re.search(r'// #(7f[0-9a-f]{6})\b', line)
    if r:
        rid = int(r.group(1), 16)
        print('  R:' + res.get(rid, hex(rid)))
        continue
    inv = re.search(r'\|\d+: invoke-\S+ .*?\}, ([A-Za-z0-9_$]+)\.([A-Za-z0-9_$<>]+):(\([^)]*\)\S+)', line)
    if inv:
        target = inv.group(1)
        # skip noise from compose runtime
        print('  I:%s.%s %s' % (target, inv.group(2), inv.group(3)))
        continue
