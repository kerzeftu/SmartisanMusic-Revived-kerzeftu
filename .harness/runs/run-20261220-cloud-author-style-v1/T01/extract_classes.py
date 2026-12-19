#!/usr/bin/env python3
"""T01: dump const-strings and resource IDs for selected APK classes."""
import re
import sys

base = '/home/kerze/SmartisanMusic/.harness/runs/run-20261219-netease-recovery-v1/T06/apk/'
want = set(sys.argv[1:])
res = {}
for line in open(base + 'resources.txt', encoding='utf-8', errors='replace'):
    m = re.match(r'\s+resource (0x[0-9a-f]+) (\S+)', line)
    if m:
        res[int(m.group(1), 16)] = m.group(2)

inclass = False
curc = None
curm = None
pn = None
in_methods = False
for line in open(base + 'dexdump-d.txt', encoding='utf-8', errors='replace'):
    m = re.match(r"  Class descriptor  : '(.+)'", line)
    if m:
        inclass = m.group(1) in want
        curc = m.group(1) if inclass else None
        curm = None
        pn = None
        in_methods = False
        if inclass:
            print('\n===== CLASS ' + curc)
        continue
    if not inclass:
        continue
    if re.match(r"  (Direct|Virtual) methods\s*-\s*$", line):
        in_methods = True
        continue
    if re.match(r"  (Static|Instance) fields\s*-\s*$", line):
        in_methods = False
        curm = None
        continue
    if not in_methods:
        continue
    m = re.match(r"    #\d+ +: \(in .+\)", line)
    if m:
        curm = None
        continue
    m = re.match(r"      name          : '(.+)'", line)
    if m:
        pn = m.group(1)
        continue
    m = re.match(r"      type          : '(.+)'", line)
    if m:
        curm = pn
        print('--- METHOD %s %s' % (curm, m.group(1)))
        continue
    if curm is None:
        continue
    m = re.search(r'const-string(?:/jumbo)? [^,]+, "(.*)" // string@', line)
    if m:
        print('  S:' + m.group(1))
        continue
    m = re.search(r'// #(7f[0-9a-f]{6})\b', line)
    if m:
        rid = int(m.group(1), 16)
        print('  R:' + res.get(rid, hex(rid)))
