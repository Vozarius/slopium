"""Analyze one -PfactoryBankAB telemetry archive (Python 3.10+)."""
import argparse
import csv
import json
import statistics
import sys
import zipfile
from collections import defaultdict

ORDER = (0,1,3,2,1,2,0,3,2,3,1,0)


def read(path):
    marks, frames, cost, bank, scene = [], {}, {}, {}, set()
    with zipfile.ZipFile(path) as archive:
        summary = json.loads(archive.read("summary.json"))
        if summary["droppedRows"] or summary["settings"]["frameGenerationMode"] != "OFF":
            raise ValueError("Incomplete recording or frame generation enabled")
        for line in archive.open("timeline.tsv"):
            kind, *data = line.decode().rstrip().split("\t")
            if kind == "mark":
                marks.append(int(data[0]))
            elif kind == "frame":
                frames[int(data[1])] = data
            elif kind == "cost":
                cost[int(data[0])] = int(data[2])
            elif kind == "bank":
                bank[int(data[0])] = list(map(int,data[1:]))
            elif kind == "scene":
                scene.add((data[3],data[6],data[12]))
    if scene != {("32","false","flywheel:indirect")} or len(marks)!=3*len(ORDER):
        raise ValueError(f"Unexpected scene {scene} or marks {len(marks)}")
    return marks, frames, cost, bank


def analyze(path, warmup=2, detail=False):
    marks, frames, cost, bank = read(path)
    for phase in range(3):
        groups=defaultdict(list)
        for group, mode in enumerate(ORDER):
            k=phase*len(ORDER)+group
            begin=marks[k]
            end=min(begin+6_000_000,marks[k+1] if k+1<len(marks) else begin+6_000_000)
            ids=[i for i,f in frames.items() if begin+warmup*1e6<=int(f[0])-int(f[2]) and int(f[0])<end]
            if not ids or int(frames[ids[-1]][0])<end-500_000:
                raise ValueError(f"Short interval {k}")
            if any(frames[i][6:9]!=["false","false","true"] or int(frames[i][13])
                   or tuple(map(float,frames[i][9:11]))!=(-90,10) for i in ids):
                raise ValueError(f"Changed camera, inactive or generated frame in {k}")
            mode ^= phase
            groups[mode].extend(ids)
            if detail:
                yield metrics(phase, group, mode, ids, frames, cost, bank)
        for mode, ids in sorted(groups.items()):
            yield metrics(phase, "total", mode, ids, frames, cost, bank)


def metrics(phase, group, mode, ids, frames, cost, bank):
    durations=sorted(int(frames[i][2]) for i in ids)
    ticks=sum(int(frames[i][5]) for i in ids)
    if not ticks:
        raise ValueError("No ticks")
    def delta(j):
        return round(sum(bank[i][j]-bank[i-1][j] for i in ids)/ticks,2)

    def avg(j):
        return round(statistics.mean(bank[i][j] for i in ids),2)

    return dict(view=(59.8,56,45)[phase], window=group, mode=mode,
                cursor=bool(mode&1), budget_us=100 if mode&2 else 0,
                n=len(ids), ticks=ticks, fps=round(1e6/statistics.mean(durations),2),
                frame=round(statistics.mean(durations)/1000,3),
                p95=durations[(95*len(ids)-1)//100]/1000,
                within60=round(100*sum(x<=16666 for x in durations)/len(ids),1),
                render=round(statistics.mean(int(frames[i][3]) for i in ids)/1000,3),
                tick=round(sum(int(frames[i][4]) for i in ids)/ticks/1000,3),
                be=round(sum(cost[i] for i in ids)/ticks/1000,3),
                parked=delta(0), cargo=delta(1),
                granted=avg(2), limited=avg(3), overdue=avg(4), synchronous_us=avg(5))


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    parser.add_argument("--warmup",type=int,default=2,choices=range(1,5))
    parser.add_argument("--detail",action="store_true")
    args=parser.parse_args()
    result=list(analyze(args.archive,args.warmup,args.detail))
    writer=csv.DictWriter(sys.stdout,fieldnames=result[0].keys(),lineterminator="\n")
    writer.writeheader()
    writer.writerows(result)
