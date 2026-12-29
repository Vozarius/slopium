"""Analyze one Slopium -PfactoryCullAB recording, with a warmup per state change."""
import argparse
import csv
import json
import statistics
import sys
import zipfile
from collections import defaultdict

STATES = (True, False, False, True, False, True, True, False)
VIEWS = ("stone", "glass", "panels")


def read(path):
    rows = defaultdict(dict)
    marks = []
    with zipfile.ZipFile(path) as archive:
        summary = json.loads(archive.read("summary.json"))
        if summary["droppedRows"] or summary["settings"]["frameGenerationMode"] != "OFF":
            raise ValueError("Dropped rows or generation enabled")
        for line in archive.open("timeline.tsv"):
            kind, *data = line.decode().rstrip().split("\t")
            if kind == "mark":
                marks.append(int(data[0]))
            elif kind == "scene":
                if data[3] != "32" or data[6] != "false" or data[12] != "flywheel:indirect":
                    raise ValueError("Unexpected distance, VSync or Flywheel backend")
            elif kind == "frame":
                rows[kind][int(data[1])] = data
            elif kind in {"gpuDraw", "gpuStages", "work", "walls", "cost"}:
                rows[kind][int(data[0])] = list(map(int, data))
    if len(marks) != len(STATES)*len(VIEWS):
        raise ValueError("Expected 24 marks in a factory culling trial")
    return rows, marks


def metrics(rows, ids):
    def mean(values):
        return round(statistics.mean(values), 3) if values else None

    def samples(kind, index):
        return [r[index] for i in ids if (r := rows[kind].get(i)) and len(r) > index and r[index] >= 0]

    def ms(kind, index):
        return mean([x/1000 for x in samples(kind, index)])

    def diff(kind, index):
        tab = rows[kind]
        return mean([(tab[i][index]-tab[i-1][index])/1000 for i in ids
                     if i in tab and i-1 in tab and min(len(tab[i]), len(tab[i-1])) > index])

    frames = [rows["frame"][i] for i in ids]
    if not frames or any(f[6:9] != ["false","false","true"] or int(f[13]) for f in frames):
        raise ValueError("Empty window, menu, lost focus, paused or generated frame")
    times = sorted(int(f[2]) for f in frames)
    ticks = sum(int(f[5]) for f in frames)
    return dict(n=len(times), fps=round(1e6*len(times)/sum(times), 2),
                frame=mean([x/1000 for x in times]), p95=times[(95*len(times)-1)//100]/1000,
                no_tick=mean([int(f[2])/1000 for f in frames if not int(f[5])]),
                tick=round(sum(int(f[4]) for f in frames)/ticks/1000, 3) if ticks else None,
                render=mean([int(f[3])/1000 for f in frames]),
                index=diff("work", 2), pool=diff("walls", 11),
                altered=mean(samples("walls", 3)), window=mean(samples("walls", 4)),
                pending=mean(samples("walls", 8)), stage=ms("gpuStages", 2),
                sodium=ms("gpuDraw", 1), flywheel=ms("gpuDraw", 2), dh=ms("gpuDraw", 3),
                skipped_dh=sum(rows["walls"][i][12]-rows["walls"][i-1][12] for i in ids
                               if i-1 in rows["walls"] and len(rows["walls"].get(i, []))>12))


def analyze(rows, marks, warmup, detail):
    for phase, view in enumerate(VIEWS):
        groups = defaultdict(list)
        pairs = []
        for j, state in enumerate(STATES):
            k = 8*phase+j
            start = marks[k]
            end = min(start+8_000_000, marks[k+1] if k+1 < len(marks) else start+8_000_000)
            ids = [i for i,f in rows["frame"].items()
                   if start+warmup*1e6 <= int(f[0])-int(f[2]) and int(f[0]) < end]
            if not ids or int(rows["frame"][ids[-1]][0]) < end-500_000:
                raise ValueError(f"Incomplete {view} window {j}")
            if any(tuple(map(float, rows["frame"][i][9:11])) != (-90, 10 if phase == 2 else 90)
                   for i in ids):
                raise ValueError("Camera rotated during measurement")
            groups[state].extend(ids)
            m = metrics(rows, ids)
            if m["altered"] is None or (not state and m["altered"]) or (state and view=="glass" and not m["window"]):
                raise ValueError(f"{view} window {j}: culling state did not settle")
            if detail:
                yield dict(scene=view, window_id=j, enabled=state, **m)
            if j%2 == 0:
                first = m["frame"]
            else:
                pairs.append(round((first-m["frame"])*(1 if state else -1), 3))
        for state in (False, True):
            yield dict(scene=view, window_id="total", enabled=state, **metrics(rows, groups[state]))
        print(view, "paired savings off-on (ms)", pairs, file=sys.stderr)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    parser.add_argument("--warmup", type=int, default=4, choices=range(1,7))
    parser.add_argument("--detail", action="store_true")
    args = parser.parse_args()
    result = list(analyze(*read(args.archive), args.warmup, args.detail))
    writer = csv.DictWriter(sys.stdout, fieldnames=result[0].keys(), lineterminator="\n")
    writer.writeheader()
    writer.writerows(result)
