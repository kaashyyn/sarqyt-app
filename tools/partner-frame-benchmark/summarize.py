#!/usr/bin/env python3
"""Summarize gfxinfo's global counters; do not double-count per-window summaries."""
import argparse
import json
import re
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('directory', type=Path)
args = parser.parse_args()
summary = []
for path in sorted(args.directory.glob('*.txt')):
    text = path.read_text()
    count = re.search(r'^Total frames rendered: (\d+)', text, re.M)
    if not count:
        continue
    def metric(pattern):
        return int(re.search(pattern, text, re.M).group(1))
    total = int(count.group(1))
    janky = metric(r'^Janky frames: (\d+)')
    summary.append(dict(
        scenario=path.stem,
        frames=total,
        janky_frames=janky,
        janky_percent=round(100 * janky / total, 2) if total else None,
        legacy_janky_frames=metric(r'^Janky frames \(legacy\): (\d+)'),
        p50_ms=metric(r'^50th percentile: (\d+)ms'),
        p95_ms=metric(r'^95th percentile: (\d+)ms'),
        p99_ms=metric(r'^99th percentile: (\d+)ms'),
    ))
print(json.dumps(summary, ensure_ascii=False, indent=2))
