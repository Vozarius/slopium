"""Join measured loops to frame ids and mark windows. No extrapolation of block samples."""
import argparse
import collections
import csv
import io
import json
import math
import statistics
import sys
import zipfile


def read(path):
    data = collections.defaultdict(list)
    with zipfile.ZipFile(path) as archive:
        info = json.loads(archive.read("summary.json"))
        if info.get("profileVersion") not in (43,44) or info["droppedRows"]:
            raise ValueError("Requires a complete Beta 43 or 44 capture")
        for line in io.TextIOWrapper(archive.open("timeline.tsv"), encoding="utf-8"):
            kind, *row = line.rstrip("\n").split("\t")
            data[kind].append(row)
    return data


def summarize(data, start, end):
    frames = {f[1]: f for f in data["frame"] if f[6:9] == ["false", "false", "true"] and int(f[2]) > 0}
    loops = {r[0]: r for r in data["loop"] if r[0] in frames and start <= int(r[1]) and int(r[1])+int(r[2]) <= end}
    if not loops:
        return {"frames": 0}
    durations = sorted(int(r[2]) for r in loops.values())
    n = len(loops)
    detail = {i for i, r in loops.items() if r[12:14] == ["true", "0"]}
    def mean(col, scale=1000):
        values = [int(r[col]) for r in loops.values() if int(r[col]) >= 0]
        return round(statistics.mean(values)/scale, 4) if values else None
    result = dict(frames=n, fps=round(n*1e6/sum(int(frames[i][2]) for i in loops), 2),
                  p95_loop_ms=durations[math.ceil(.95*n)-1]/1000, cpu_ms=mean(3),
                  allocated_bytes=mean(4, 1), detailed=len(detail),
                  invalid=sum(r[13] != "0" for r in loops.values()))
    for i, name in enumerate(("tasks","tick","pre","draw","post","present","tail"), 5):
        result[name+"_ms"] = mean(i)
    result.update(tracks_events=mean(14, 1), tracks_ms=mean(15), refreshes=mean(16, 1))
    ticks = sum(int(frames[i][5]) for i in detail)
    phase = sum(int(r[2]) for r in data["cost"] if r[0] in detail)/1000
    inner = sum(int(r[4]) for r in data["blockCost"] if r[0] in detail and r[1]=="tick")/1e6
    result.update(sampled_ticks=ticks, be_phase_ms_per_tick=round(phase/ticks, 4) if ticks else None,
                  be_callbacks_ms_per_tick=round(inner/ticks, 4) if ticks and inner else None,
                  be_residual_ms_per_tick=round((phase-inner)/ticks, 4) if ticks and inner and phase else None)
    tracks = [r for r in data["blockCost"] if r[0] in detail and r[1]=="tracks"]
    result["sampled_refreshes"] = sum(int(r[3]) for r in tracks)
    result["sampled_empty"] = sum(int(r[6]) for r in tracks)
    result["sampled_refresh_ms_per_loop"] = round(sum(int(r[4]) for r in tracks)/1e6/len(detail), 5) if detail else None
    for kind in ("tick", "dispatch", "tracks"):
        costs = collections.Counter()
        for row in data["blockCost"]:
            if row[0] in detail and row[1] == kind:
                costs[row[2]] += int(row[3 if kind == "tracks" else 4])
        result[kind+"_top"] = " | ".join(f"{key}={value if kind=='tracks' else round(value/1e6,3)}"
                                        for key, value in costs.most_common(5))
    samples = [v for v in data["room"] if v[0] in loops]
    if samples:
        for i, label in enumerate(("room_builds", "room_closed", "room_glass", "room_rejections", "room_build_us", "queue_jumps"),2):
            # The first window sample is the baseline. Do not assign intervening
            # menu work to the game or count a reset as negative work.
            result[label] = sum(max(0,int(b[i])-int(a[i])) for a,b in zip(samples,samples[1:])
                                if int(b[0])==int(a[0])+1)
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    parser.add_argument("--after-mark", type=float, help="seconds after each marker, otherwise all focused loops")
    args = parser.parse_args()
    data = read(args.archive)
    windows = [(0, math.inf)] if args.after_mark is None else [
        (int(m[0]), int(m[0])+args.after_mark*1e6) for m in data["mark"]]
    if not windows:
        parser.error("no markers")
    rows = []
    for i, (start, end) in enumerate(windows):
        configs = [json.loads(v) for ts, v in data["settings"] if int(ts) <= start]
        changed = any(start < int(ts) <= end for ts, _ in data["settings"])
        options = configs[-1] if configs and not changed else {}
        rows.append(dict(window=i, empty_chains=options.get("emptyChains","mixed/unknown"),
                         room_sections=options.get("roomSections","mixed/unknown"),
                         wake_queue=options.get("wakeQueue","mixed/unknown"),
                         **summarize(data, start, end)))
    writer = csv.DictWriter(sys.stdout, fieldnames=list(dict.fromkeys(k for row in rows for k in row)), lineterminator="\n")
    writer.writeheader()
    writer.writerows(rows)
