"""Compare Slopium Beta 30–38 archives by active time and by marker. Python 3.10+."""
import argparse
import csv
import io
import json
import statistics as stats
import sys
import zipfile
from collections import defaultdict
from pathlib import Path


def summarize(frames, rows):
    durations = [int(f[2]) for f in frames]
    ids = {f[1] for f in frames}
    ticks = sum(int(f[5]) for f in frames)
    samples = defaultdict(list)
    for frame in frames:
        per_frame = defaultdict(int)
        for field in frame[14:]:
            stage, _, duration = field.partition("=")
            per_frame[stage] += int(duration)
        for stage, duration in per_frame.items():
            samples[stage].append(duration)

    def values(kind, index):
        return [int(row[index]) for key, row in rows[kind].items() if key in ids and len(row)>index]

    def mean_ms(values):
        return round(stats.mean(values) / 1000, 3) if values else ""

    def counter_mean(kind, index, divisor=1):
        table = rows[kind]
        deltas = [int(table[k][index])-int(prev[index]) for k in ids
                        if k in table and len(table[k]) > index
                        and (prev := table.get(str(int(k)-1))) and len(prev)>index
                        and int(table[k][index]) >= int(prev[index])]
        return round(stats.mean(deltas)/divisor, 3) if deltas else ""

    def counter_per_tick(kind, index):
        table = rows[kind]
        samples = [(int(table[f[1]][index])-int(prev[index]), int(f[5])) for f in frames
                   if f[1] in table and len(table[f[1]]) > index
                   and (prev := table.get(str(int(f[1])-1))) and len(prev)>index
                   and int(table[f[1]][index]) >= int(prev[index])]
        count = sum(t for _,t in samples)
        return round(sum(n for n,_ in samples)/count, 2) if count else ""

    def average_count(index, kind="walls"):
        counts = values(kind, index)
        return round(stats.mean(counts), 1) if counts else ""

    def median_ms(tick_count):
        group = [int(f[2]) for f in frames if int(f[5]) == tick_count]
        return round(stats.median(group) / 1000, 3) if group else ""

    costs = values("cost", 2)
    finish = values("cost",16)
    drains = values("cost",17)
    return {
        "frames": len(ids),
        "active_s": round(sum(durations) / 1e6, 3),
        "fps": round(1e6 / stats.mean(durations), 2),
        "p95_ms": round(stats.quantiles(durations, n=20, method="inclusive" if len(ids) < 20 else "exclusive")[18] / 1000, 3) if len(ids) > 1 else "",
        "within60_pct": round(sum(t * 60 <= 1000000 for t in durations) * 100 / len(ids), 2),
        "median_no_tick_ms": median_ms(0),
        "median_one_tick_ms": median_ms(1),
        "ms_per_tick": round(sum(int(f[4]) for f in frames) / ticks / 1000, 3) if ticks else "",
        "be_per_tick_ms": round(sum(costs) / ticks / 1000, 3) if ticks and len(costs) == len(ids) else "",
        "render_ms": mean_ms([int(f[3]) for f in frames]),
        "solid_ms": mean_ms(samples["minecraft:after_solid_blocks"]),
        "be_ms": mean_ms(samples["minecraft:after_block_entities"]),
        "paths_ms": round(sum(values("paths", 3)) / len(ids) / 1000, 3),
        "xaero_ms": mean_ms(values("work", 1)),
        "gpu_n": len(values("gpu", 1)),
        "gpu_span_ms": mean_ms(values("gpu", 1)),
        "gpu_solid_ms": mean_ms(values("gpuStages", 2)),
        "gpu_be_ms": mean_ms(values("gpuStages", 4)),
        "gpu_sodium_solid_ms": mean_ms([v for v in values("gpuDraw", 1) if v >= 0]),
        "gpu_flywheel_ms": mean_ms([v for v in values("gpuDraw", 2) if v >= 0]),
        "gpu_dh_ms": mean_ms([v for v in values("gpuDraw", 3) if v >= 0]),
        "index_ms": counter_mean("work", 2, 1000),
        "pool_ms": counter_mean("walls", 11, 1000),
        "skipped_dh_draws_per_frame": counter_mean("distant",len(row)-1)
            if len(row := next(iter(rows["distant"].values()),()))>=10 else counter_mean("walls", 12),
        "tracked_visuals": average_count(1),
        "altered_visuals": average_count(3),
        "window_visuals": average_count(4),
        "pending_rays": average_count(8),
        "flywheel_sync_ms": mean_ms(values("pipeline", 1)),
        "flywheel_render_ms": mean_ms(values("pipeline", 2)),
        "upload_ms": mean_ms(values("pipeline", 5)),
        "swap_ms": mean_ms(values("pipeline", 6)),
        "dh_cpu_ms": mean_ms(values("cost", 14)),
        "xaero_finish_ms": mean_ms(finish),
        "xaero_finish_max_ms": max(finish)/1000 if finish else "",
        "xaero_finish_count": sum(drains) if drains else "",
        "debug_overlay_cpu_ms": mean_ms(values("cost", 15)),
        "far_entries": counter_mean("cost", 11),
        "plane_hits": counter_mean("cost", 12),
        "filter_ms": counter_mean("cost", 13, 1000),
        "particle_tick_ms": round(sum(values("cost",3))/ticks/1000,3) if ticks and len(costs)==len(ids) else "",
        "entity_tick_ms": round(sum(values("cost",1))/ticks/1000,3) if ticks and len(costs)==len(ids) else "",
        "dh_tested_quads": counter_mean("distant",1),
        "dh_omitted_quads": counter_mean("distant",2),
        "compact_per_tick": counter_per_tick("distant",5),
        "particle_queries_per_tick": counter_per_tick("distant",6),
        "particle_hits_per_tick": counter_per_tick("distant",7),
        "particle_empty_per_tick": counter_per_tick("distant",8),
        "bank_per_tick": counter_per_tick("bank",1),
        "cargo_per_tick": counter_per_tick("bank",2),
        "bank_skipped_per_frame": counter_mean("bank", 1),
        "cargo_protected_per_frame": counter_mean("bank", 2),
        "budget_granted": average_count(3, "bank"),
        "budget_limited": average_count(4, "bank"),
        "budget_overdue": average_count(5, "bank"),
        "budget_sync_ms": mean_ms(values("bank", 6)),
    }


def profile(config):
    disabled = not config.get("enabled")
    mode = "off" if disabled else next((name for key, name in [
        ("freezeCreateClientTicks", "freeze"), ("occludeCreateTicks", "occlusion"),
        ("distanceCreateTicks", "distance"), ("throttleHiddenCreate", "entityculling")
    ] if config.get(key)), "off")
    budget = 0 if disabled or not config.get("throttleCreateVisuals") or config.get("freezeCreateAnimations") else config.get("createVisualBudgetUs", 0)
    return (config.get("preset", "manual" if "settingsRevision" in config else "legacy"), mode, mode == "distance" and config.get("tickerBank", False), budget)


def compare(path, radii, windows, split_ms=None):
    frames, marks = [], []
    rows = defaultdict(dict)
    with zipfile.ZipFile(path) as archive:
        info = json.loads(archive.read("summary.json"))
        changes = [(0, profile(info.get("settings", {})))]
        with archive.open("timeline.tsv") as data:
            for line in io.TextIOWrapper(data, encoding="utf-8"):
                kind, *row = line.rstrip("\n").split("\t")
                if kind == "frame" and int(row[2]) and row[6:9] == ["false", "false", "true"]:
                    frames.append(row)
                elif kind == "settings":
                    changes.append((int(row[0]), profile(json.loads(row[1]))))
                elif kind == "mark":
                    marks.append(int(row[0]) / 1e6)
                elif kind in {"work", "gpu", "gpuStages", "gpuDraw", "pipeline", "cost", "paths", "walls", "bank", "distant"}:
                    rows[kind][row[0]] = row
    intervals = [("all", 0, float("inf"))]
    intervals.extend((f"{m:.3f} +/- {r}", m-r, m+r) for m in marks for r in radii)
    intervals.extend((f"{a}..{b}", a, b) for a, b in windows)
    for name, start, end in intervals:
        active = [f for f in frames if start < int(f[0]) / 1e6 < end]
        if active:
            profiles = []
            cursor = 0
            for frame in active:
                while cursor + 1 < len(changes) and changes[cursor + 1][0] <= int(frame[0]):
                    cursor += 1
                profiles.append(changes[cursor][1])
            groups = [(name,active,profiles)]
            if split_ms is not None:
                for slow in (False,True):
                    for ticking in (False,True):
                        subset = [(f,p) for f,p in zip(active,profiles)
                                  if (int(f[2]) >= split_ms*1000) == slow and (int(f[5]) > 0) == ticking]
                        if subset:
                            label = f"{name} {'>=' if slow else '<'}{split_ms:g}ms {'tick' if ticking else 'no_tick'}"
                            groups.append((label, *zip(*subset)))
            for label,selected,modes in groups:
                options = {key: "|".join(dict.fromkeys(str(item[i]) for item in modes))
                           for i, key in enumerate(("preset", "tick_mode", "bank_setting", "budget_setting_us"))}
                yield {"archive": path.stem, "seconds": label, "lost_rows": info["droppedRows"],
                       "generated_max": max(int(f[13]) for f in selected), **summarize(selected, rows), **options}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archives", type=Path, nargs="+")
    parser.add_argument("--radius", action="append", type=float, help="Seconds around each mark (default 2 and 10)")
    parser.add_argument("--window", nargs=2, action="append", type=float, default=[], metavar=("START", "END"))
    parser.add_argument("--split-ms", type=float, help="Also split by frame duration and presence of client ticks")
    args = parser.parse_args()
    if args.split_ms is not None and not 0 < args.split_ms < float("inf"):
        parser.error("--split-ms must be positive and finite")
    writer = None
    for path in args.archives:
        for record in compare(path, args.radius or [2, 10], args.window, args.split_ms):
            if writer is None:
                writer = csv.DictWriter(sys.stdout, fieldnames=record, lineterminator="\n")
                writer.writeheader()
            writer.writerow(record)
