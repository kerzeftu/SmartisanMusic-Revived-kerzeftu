#!/usr/bin/env python3
"""T07: read-only extraction of APK string resources vs repo strings.xml.

Inputs (read-only):
  ../run-20261219-netease-recovery-v1/T06/apk/resources.txt  (aapt2 dump resources of author APK)
  ../../../app/src/main/res/values/strings.xml
Outputs (T07 only): apk_strings.json, apk_strings_cn.txt, strings_diff.md
"""
import json
import os
import re
import xml.etree.ElementTree as ET

here = os.path.dirname(os.path.abspath(__file__))
src = os.path.join(here, "..", "..", "run-20261219-netease-recovery-v1", "T06", "apk", "resources.txt")
repo_strings = os.path.join(here, "..", "..", "..", "..", "app", "src", "main", "res", "values", "strings.xml")

lines = open(src, encoding="utf-8", errors="replace").read().splitlines()
out = {}
for i, l in enumerate(lines):
    m = re.match(r"\s+resource (0x[0-9a-f]+) string/(\S+)", l)
    if not m:
        continue
    vals = []
    j = i + 1
    while j < len(lines) and not re.match(r"\s+resource 0x", lines[j]) and not lines[j].startswith("  type "):
        mm = re.match(r'\s+\(\) "(.*)"', lines[j])
        if mm:
            vals.append(mm.group(1))
        j += 1
    out[m.group(2)] = " | ".join(vals)

here_json = os.path.join(here, "apk_strings.json")
json.dump(out, open(here_json, "w", encoding="utf-8"), ensure_ascii=False, indent=0)

cn = [(k, v) for k, v in out.items() if re.search(r"[\u4e00-\u9fff]", v)]
with open(os.path.join(here, "apk_strings_cn.txt"), "w", encoding="utf-8") as f:
    for k, v in sorted(cn):
        f.write(f"{k}={v}\n")

repo = {}
root = ET.parse(repo_strings).getroot()
for el in root.findall("string"):
    name = el.get("name")
    if name:
        repo[name] = "".join(el.itertext())

apk_names = set(out)
repo_names = set(repo)
with open(os.path.join(here, "strings_diff.md"), "w", encoding="utf-8") as f:
    f.write("# APK string resources vs repo strings.xml\n\n")
    f.write(f"- APK string resources: {len(apk_names)}\n- Repo string resources: {len(repo_names)}\n\n")
    f.write("## In APK, missing from repo (sorted)\n\n")
    for n in sorted(apk_names - repo_names):
        f.write(f"- `{n}` = {out[n]!r}\n")
    f.write("\n## In repo, not in APK\n\n")
    for n in sorted(repo_names - apk_names):
        f.write(f"- `{n}` = {repo[n]!r}\n")
    f.write("\n## Same name, different value\n\n")
    for n in sorted(apk_names & repo_names):
        if out[n].strip() != repo[n].strip():
            f.write(f"- `{n}`: APK={out[n]!r} REPO={repo[n]!r}\n")
print("apk strings", len(apk_names), "repo", len(repo_names), "cn", len(cn))
