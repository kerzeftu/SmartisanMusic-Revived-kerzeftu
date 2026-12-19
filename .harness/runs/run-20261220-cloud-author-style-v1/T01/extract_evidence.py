#!/usr/bin/env python3
"""T01 read-only extraction: author APK dexdump method -> string/resource evidence.

Inputs (read-only):
  .harness/runs/run-20261219-netease-recovery-v1/T06/apk/resources.txt
  .harness/runs/run-20261219-netease-recovery-v1/T06/apk/dexdump-d.txt
Output (T01 only): ui_evidence.txt
"""
import os
import re

here = os.path.dirname(os.path.abspath(__file__))
root = os.path.abspath(os.path.join(here, "..", "..", "..", ".."))
src_dir = os.path.join(root, ".harness", "runs", "run-20261219-netease-recovery-v1", "T06", "apk")

# 1. resource id -> name
res_names = {}
with open(os.path.join(src_dir, "resources.txt"), encoding="utf-8", errors="replace") as f:
    for line in f:
        m = re.match(r"\s+resource (0x[0-9a-f]+) (\S+)", line)
        if m:
            res_names[int(m.group(1), 16)] = m.group(2)

# 2. parse dexdump-d.txt into classes/methods
classes = []  # (descriptor, [(name, type, [events])])
cur_class = None
cur_method = None
cur_events = None
with open(os.path.join(src_dir, "dexdump-d.txt"), encoding="utf-8", errors="replace") as f:
    for line in f:
        m = re.match(r"  Class descriptor  : '(.+)'", line)
        if m:
            cur_method = None
            cur_class = [m.group(1), []]
            classes.append(cur_class)
            continue
        if cur_class is None:
            continue
        m = re.match(r"    #\d+ +: \(in .+\)", line)
        if m:
            cur_method = None
            continue
        m = re.match(r"      name          : '(.+)'", line)
        if m:
            pending_name = m.group(1)
            continue
        m = re.match(r"      type          : '(.+)'", line)
        if m and 'pending_name' in locals():
            cur_method = [pending_name, m.group(1), []]
            cur_class[1].append(cur_method)
            cur_events = cur_method[2]
            continue
        if cur_events is None:
            continue
        s = re.search(r'const-string(?:/jumbo)? [^,]+, "(.*)" // string@', line)
        if s:
            cur_events.append("S:" + s.group(1))
            continue
        r = re.search(r"// #(7f[0-9a-f]{6})\b", line)
        if r:
            rid = int(r.group(1), 16)
            cur_events.append("R:" + res_names.get(rid, hex(rid)))

# 3. select classes that reference cloud strings or cloud resources
keys = ["云音乐", "每日歌曲推荐", "推荐歌单", "听歌排行", "精选歌单", "云盘", "我喜欢的歌曲", "私人", "榜单", "心动模式", "我的", "评论"]
cloud_res = ["cloud_entry_", "tabbar_cloud_music", "morepage_cloud_music", "tab_cloud_music", "collect_music"]

def is_cloud(events):
    return any(
        (e.startswith("S:") and any(k in e[2:] for k in keys))
        or (e.startswith("R:") and any(k in e[2:] for k in cloud_res))
        for e in events
    )

out = []
for desc, methods in classes:
    hit_methods = [(n, t, ev) for (n, t, ev) in methods if is_cloud(ev)]
    if not hit_methods:
        continue
    out.append("=" * 100)
    out.append("CLASS " + desc)
    for n, t, ev in hit_methods:
        out.append("-" * 80)
        out.append(f"METHOD {n}{t}")
        for e in ev:
            out.append("  " + e)

with open(os.path.join(here, "ui_evidence.txt"), "w", encoding="utf-8") as f:
    f.write("\n".join(out) + "\n")

print("classes", len(classes), "hit classes", sum(1 for block in out if block.startswith("CLASS ")))
