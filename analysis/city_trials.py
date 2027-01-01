"""Read the isolated city fixture's paired frame intervals and marked telemetry."""
import argparse
import csv
import io
import json
import re
import statistics
import sys
import zipfile
from collections import defaultdict
from pathlib import Path

from compare_telemetry import summarize


def results(log, archive, root, individual=False):
    text = log.read_text(errors="replace")
    windows = re.findall(r"CITY result (\d+) (\w+) (\w+) fps=", text)
    segments = [list(map(int, row)) for row in re.findall(
        r"CITY GPU samples=(\d+) upload/depth\+cull/solid/OIT us=\[(\d+), (\d+), (\d+), (\d+)\]", text)]
    if segments and (len(segments) != len(windows) or not all(row[0] for row in segments)):
        raise ValueError("Incomplete Flywheel GPU samples")
    marks, frames, scenes = [], [], []
    rows = defaultdict(dict)
    with zipfile.ZipFile(archive) as z:
        info = json.loads(z.read("summary.json"))
        if info["reason"] != "command" or info["droppedRows"] or info["settings"]["frameGenerationMode"] != "OFF":
            raise ValueError("Invalid telemetry")
        heavy="mode export42" in text
        if info["distantHorizons"]["radiusChunks"] != (2048 if heavy else 256):
            raise ValueError("Unexpected LOD radius")
        for line in io.TextIOWrapper(z.open("timeline.tsv"), encoding="utf-8"):
            kind, *r = line.rstrip().split("\t")
            if kind == "frame":
                frames.append(r)
            elif kind == "mark":
                marks.append(int(r[0]))
            elif kind == "scene":
                scenes.append(r)
            elif kind == "dhSettings" and json.loads(r[1]) != info["distantHorizons"]:
                raise ValueError("LOD settings changed during trial")
            elif kind in {"work", "gpu", "gpuStages", "gpuDraw", "pipeline", "cost", "paths", "walls", "bank", "distant"}:
                rows[kind][r[0]] = r
    if not windows or len(marks) != len(windows) or not scenes:
        raise ValueError("City marks do not match log")
    if any(s[1:5] != ["2560","1385", * (["12","32"] if heavy else ["32","8"])] or s[6] != "false" for s in scenes):
        raise ValueError("Unexpected scene options")
    print(info["integrations"], set((s[11],s[12]) for s in scenes), file=sys.stderr)
    groups = defaultdict(list)
    for i, (stamp, name, mode) in enumerate(windows):
        times = json.loads((root / f"factory-{stamp}-{i}.json").read_text())
        # renderPost and the telemetry callback are separate events. Leave
        # margins at both ends for mark and screenshot work.
        a = marks[i]+150000
        b = marks[i]+sum(times)*1000-150000
        fs = [f for f in frames if a < int(f[0]) < b]
        if not fs or any(f[6:9] != ["false","false","true"] or int(f[13]) != 0 for f in fs):
            raise ValueError(f"Unusable window {i}")
        groups[name, mode, i if individual else None].append((times,fs,i))
    for (name, mode, window), runs in groups.items():
        times = [t for run, _, _ in runs for t in run]
        fs = [f for _, run, _ in runs for f in run]
        stages = {}
        if segments:
            samples = [segments[i] for _,_,i in runs]
            for col, key in enumerate(("before_depth", "depth_cull", "solid", "oit"), 1):
                stages[f"fw_{key}_ms"] = round(sum(s[0]*s[col] for s in samples)/sum(s[0] for s in samples)/1000,3)
        metrics = summarize(fs, rows)
        q = statistics.quantiles(times,n=100,method="inclusive")
        yield dict(view=name,variant=mode,window=window,runs=len(runs),frames=len(times),
                   fps=round(1000/statistics.mean(times),2),
                   by_run="/".join(f"{1000/statistics.mean(t):.2f}" for t,_,_ in runs),
                   **stages,
                   p50=round(q[49],2),p95=round(q[94],2),p99=round(q[98],2),worst=round(max(times),2),
                   within60=round(100*sum(t*60<=1000 for t in times)/len(times),2),
                   **{k:metrics[k] for k in ("ms_per_tick","be_per_tick_ms","particle_tick_ms","render_ms",
                          "be_ms","paths_ms","gpu_flywheel_ms","gpu_dh_ms","dh_cpu_ms","gpu_span_ms",
                          "dh_tested_quads","dh_omitted_quads","tracked_visuals","swap_ms","pool_ms",
                          "flywheel_sync_ms","flywheel_render_ms","skipped_dh_draws_per_frame","bank_per_tick","compact_per_tick")})


if __name__ == "__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("log",type=Path)
    p.add_argument("archive",type=Path)
    p.add_argument("--individual",action="store_true",help="Report each window separately")
    args=p.parse_args()
    items=list(results(args.log,args.archive,args.archive.parent.parent,args.individual))
    writer=csv.DictWriter(sys.stdout,fieldnames=items[0],lineterminator="\n")
    writer.writeheader()
    writer.writerows(items)
