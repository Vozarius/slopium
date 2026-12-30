"""Analyze one -PfactoryBankAB telemetry archive (Python 3.10+)."""
import argparse
import csv
import json
import statistics
import sys
import zipfile
from collections import defaultdict

ORDER = (0,1,3,2,1,2,0,3,2,3,1,0)
TRIPLE = (7,0,3,4,1,6,5,2,4,3,6,1,2,5,0,7)


def read(path):
    marks, frames, cost, bank, scene = [], {}, {}, {}, set()
    distant, gpu, configs = {}, {}, []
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
                cost[int(data[0])] = list(map(int, data[1:]))
            elif kind == "bank":
                bank[int(data[0])] = list(map(int,data[1:]))
            elif kind == "distant":
                distant[int(data[0])] = list(map(int,data[1:]))
            elif kind == "gpuDraw":
                gpu[int(data[0])] = int(data[3])
            elif kind == "settings":
                configs.append((int(data[0]),json.loads(data[1])))
            elif kind == "scene":
                scene.add((data[3],data[6],data[12]))
    order = TRIPLE if len(marks)==3*len(TRIPLE) else ORDER
    if scene != {("32","false","flywheel:indirect")} or len(marks)!=3*len(order):
        raise ValueError(f"Unexpected scene {scene} or marks {len(marks)}")
    return marks, frames, cost, bank, summary["settings"], order, distant, gpu, configs


def analyze(path, warmup=2, detail=False, pooled=False):
    marks, frames, cost, bank, settings, order, distant, gpu, configs = read(path)
    # The second trial keeps indexed tickers on and alternates the particle cache on bit 1.
    particle_trial = order is TRIPLE and len({c.get("cacheParticleSpace") for _,c in configs})>1
    worker_trial = order is TRIPLE and len({c.get("distantWorkers") for _,c in configs})>1
    combined=defaultdict(list)
    for phase in range(3):
        groups=defaultdict(list)
        for group, mode in enumerate(order):
            k=phase*len(order)+group
            begin=marks[k]
            end=min(begin+6_000_000,marks[k+1] if k+1<len(marks) else begin+6_000_000)
            ids=[i for i,f in frames.items() if begin+warmup*1e6<=int(f[0])-int(f[2]) and int(f[0])<end]
            if not ids or int(frames[ids[-1]][0])<end-500_000:
                raise ValueError(f"Short interval {k}")
            if any(frames[i][6:9]!=["false","false","true"] or int(frames[i][13])
                   or tuple(map(float,frames[i][9:11]))!=(-90,10) for i in ids):
                raise ValueError(f"Changed camera, inactive or generated frame in {k}")
            mode ^= phase
            if order is TRIPLE:
                active = next((s for t,s in reversed(configs) if t <= int(frames[ids[0]][0])),settings)
                change = "cacheParticleSpace" if particle_trial else "tickerBank"
                first_active = active[change]
                if particle_trial:
                    # Early eight-counter archives logged no settings row on a cache-only switch
                    # between cameras. Require the exact tested path on every tick in that window.
                    tick_ids=[i for i in ids if int(frames[i][5])]
                    if not tick_ids or any((distant[i][5]>distant[i-1][5]) != bool(mode&1) for i in tick_ids):
                        raise ValueError(f"Particle path does not match trial {k}")
                    if len(distant[ids[0]])==8 and phase and group==0 and not any(
                            begin<=t<=int(frames[ids[0]][0]) for t,_ in configs):
                        first_active=bool(mode&1)
                if (first_active,active["createVisualBudgetUs"],active["distantGeometry"]) != (
                        bool(mode&1),250 if worker_trial or mode&2 else 0,bool(mode&4)) or not all(active.get(key) for key in
                        ("enabled","batchCreateTicks","linearTicks","distanceCreateTicks","throttleCreateVisuals")):
                    raise ValueError(f"Unexpected active settings in {k}")
                if worker_trial and active["distantWorkers"]!=bool(mode&2):
                    raise ValueError(f"Unexpected worker priority in {k}")
                if particle_trial and not active["tickerBank"]:
                    raise ValueError(f"Indexer off during particle trial {k}")
            groups[mode].extend(ids)
            if pooled: combined[mode].extend(ids)
            if detail:
                yield metrics(phase, group, mode, ids, frames, cost, bank, settings, distant, gpu, order, particle_trial, worker_trial)
        for mode, ids in sorted(groups.items()):
            yield metrics(phase, "total", mode, ids, frames, cost, bank, settings, distant, gpu, order, particle_trial, worker_trial)
    for mode, ids in sorted(combined.items()):
        yield metrics(3, "total", mode, ids, frames, cost, bank, settings, distant, gpu, order, particle_trial, worker_trial)


def metrics(phase, group, mode, ids, frames, cost, bank, settings, distant, gpu, order, particle_trial, worker_trial):
    durations=sorted(int(frames[i][2]) for i in ids)
    ticks=sum(int(frames[i][5]) for i in ids)
    if not ticks:
        raise ValueError("No ticks")
    def delta(j):
        return round(sum(bank[i][j]-bank[i-1][j] for i in ids)/ticks,2)

    def avg(j):
        return round(statistics.mean(bank[i][j] for i in ids),2)

    planes = len(cost[ids[0]]) >= 13
    plane_trial = planes and "linearTicks" not in settings
    def mean_draw(stage):
        return round(statistics.mean(sum(int(entry.split("=")[1]) for entry in frames[i][14:]
            if entry.startswith("minecraft:after_" + stage + "=")) for i in ids) / 1000,3)
    def counter(index):
        return round(statistics.mean(cost[i][index] - cost[i-1][index] for i in ids), 2)
    def mesh(col, divisor=len(ids)):
        if not distant or len(distant[ids[0]])<=col: return ""
        return round(sum(distant[i][col]-distant[i-1][col] for i in ids)/divisor,2)
    dh=[gpu[i] for i in ids if gpu.get(i,-1)>=0]
    return dict(view=(59.8,56,45,"all")[phase], window=group, mode=mode,
                cursor=particle_trial or bool(mode&1), particle_space=bool(mode&1) if particle_trial else "",
                particle=round(sum(cost[i][2] for i in ids)/ticks/1000,3),
                particle_queries=mesh(5,ticks),particle_hits=mesh(6,ticks),particle_empty=mesh(7,ticks),
                budget_us=(250 if order is TRIPLE else 100) if plane_trial or worker_trial or mode&2 else 0,
                distant=bool(mode&4) if order is TRIPLE else "",
                workers=bool(mode&2) if worker_trial else "",worker_calls=mesh(8) if worker_trial else "",
                dh_skips=mesh(9 if len(distant.get(ids[0],()))==10 else 8),
                dh_cpu=round(statistics.mean(cost[i][13] for i in ids)/1000,3) if len(cost[ids[0]])>=14 else "",
                dh_gpu=round(statistics.mean(dh)/1000,3) if dh else "",
                quads=mesh(0),rejected=mesh(1),buffers=mesh(2),empty=mesh(3),compact=mesh(4,ticks),
                group_bounds=bool(mode&2) if plane_trial else settings.get("groupBounds",""),
                linear=(particle_trial or bool(mode&1)) and settings.get("linearTicks",False),
                render_be=mean_draw("block_entities"),
                plane_hits=counter(11) if planes else "", filter_us=counter(12) if planes else "",
                n=len(ids), ticks=ticks, fps=round(1e6/statistics.mean(durations),2),
                frame=round(statistics.mean(durations)/1000,3),
                p95=durations[(95*len(ids)-1)//100]/1000,
                within60=round(100*sum(x<=16666 for x in durations)/len(ids),2),
                over_budget_pct=round(100*sum(bank[i][5]>(250 if order is TRIPLE else 100) for i in ids)/len(ids),2)
                    if plane_trial or worker_trial or mode&2 else "",
                render=round(statistics.mean(int(frames[i][3]) for i in ids)/1000,3),
                tick=round(sum(int(frames[i][4]) for i in ids)/ticks/1000,3),
                be=round(sum(cost[i][1] for i in ids)/ticks/1000,3),
                parked=delta(0), cargo=delta(1),
                granted=avg(2), limited=avg(3), overdue=avg(4), synchronous_us=avg(5))


def effects(path, warmup=2, skip_first_octet=False):
    """Match the two states of one option within each camera and eight-window cycle."""
    windows = [r for r in analyze(path, warmup, True) if r["window"] != "total"]
    if len(windows)!=48:
        raise ValueError("This report needs an eight-mode recording")
    if skip_first_octet:
        windows=windows[8:]
    first="particle_space" if windows[0]["particle_space"]!="" else "ticker_bank"
    second="dh_worker" if windows[0]["workers"]!="" else "visual_budget"
    for bit,label in ((1,first),(2,second),(4,"dh_geometry")):
        pairs = [(x,y) for x in windows for y in windows if not x["mode"]&bit
                 and x["view"]==y["view"] and x["window"]//8==y["window"]//8
                 and x["mode"]^bit==y["mode"]]
        for metric in ("frame","render","tick","be","particle","dh_cpu","dh_gpu","synchronous_us"):
            weight="ticks" if metric in ("tick","be","particle") else "n"
            def weighted(side):
                return round(sum(p[side][metric]*p[side][weight] for p in pairs)
                             /sum(p[side][weight] for p in pairs),3)
            diff=[y[metric]-x[metric] for x,y in pairs]
            yield dict(option=label, metric=metric, pairs=len(diff), off=weighted(0), on=weighted(1),
                       median_delta=round(statistics.median(diff),3), lower=sum(x<0 for x in diff))


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    parser.add_argument("--warmup",type=int,default=2,choices=range(1,5))
    parser.add_argument("--detail",action="store_true")
    parser.add_argument("--pooled",action="store_true",help="Include three-camera totals and percentiles from raw frames")
    parser.add_argument("--effects",action="store_true",help="Matched eight-mode comparisons")
    parser.add_argument("--skip-first-octet",action="store_true",help="Exclude the initial JFR start cycle from --effects")
    args=parser.parse_args()
    if args.effects and (args.detail or args.pooled):
        parser.error("--effects has no per-camera output")
    if args.skip_first_octet and not args.effects:
        parser.error("--skip-first-octet requires --effects")
    result=list(effects(args.archive,args.warmup,args.skip_first_octet) if args.effects
                else analyze(args.archive,args.warmup,args.detail,args.pooled))
    writer=csv.DictWriter(sys.stdout,fieldnames=result[0].keys(),lineterminator="\n")
    writer.writeheader()
    writer.writerows(result)
