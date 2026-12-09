#!/usr/bin/env python3
"""Generates the parallel variants of a target query scored by ScoreFidelityVariants.

Two steps, with ProfileParallelVariants in between:
  specs:    writes the parallelism specs to profile on the original input. Operators at odd depth get
            degree a and operators at even depth get b, for every (a, b) within the thread budget, so
            each run profiles the pair (a, b) on every edge.
  variants: reads the profiles and writes the variants file: up to PER_COUNT variants for each thread
            count from the sequential count + 1 to twice it, using only balanced parallelism.

Threads are counted as source + sinks + operator replicas (routers are not counted). An edge whose ends
have degrees (n, m) other than (1, 1) is balanced if each of its k streams (k = n * m, or max(n, m) if one
end has degree 1) carries between LOW / k and HIGH / k of the edge's tuples in most of the time bins that
hold at least MIN_BIN_FRACTION of the edge's tuples. A variant is allowed only if all its edges are.
"""

import argparse
import random
import re

USE_CASES = {
    "geolife-mobility": dict(
        name="GeoLife",
        others=["source", "sink"],
        depth={"user-visit": 1, "stationary-visit": 2, "cell-key": 3, "cell-hotspot": 4, "hotspot-filter": 5},
    ),
    "lcl-flow": dict(
        name="LCL",
        others=["source", "std-sink", "tou-sink"],
        depth={
            "active-day": 1,
            "tariff-router": 2,
            "std-alert-filter": 3,
            "tou-alert-filter": 3,
            "std-branch-key": 4,
            "tou-branch-key": 4,
            "std-alert-summary": 5,
            "tou-alert-summary": 5,
            "std-count-filter": 6,
            "tou-count-filter": 6,
        },
    ),
}
MIN_BIN_FRACTION = 0.01
LOW, HIGH = 0.5, 1.5
PER_COUNT = 5
SEED = 0


def sequential_threads(use_case):
    return len(USE_CASES[use_case]["depth"]) + len(USE_CASES[use_case]["others"])


def write_specs(use_case, output):
    threads = sequential_threads(use_case)
    depth = USE_CASES[use_case]["depth"]
    with open(output, "w") as f:
        for a in range(1, threads + 2):
            for b in range(1, threads + 2):
                if (a, b) != (1, 1) and a + b - 2 <= threads:
                    f.write(",".join(f"{op}={a if d % 2 else b}" for op, d in depth.items()) + "\n")


def logical_name(stream_end, names):
    """Operator (or source/sink) a replica or router belongs to, e.g. cell-key_2 -> cell-key."""
    name = stream_end.replace("-main", "")
    if "_router-" in name:
        name = name.split("_router-")[0]
    for candidate in sorted(names, key=len, reverse=True):
        if name == candidate or name.startswith(candidate + "_"):
            return candidate
    return None


def is_replica_or_sink(stream_end, names):
    name = stream_end.replace("-main", "")
    return name in names or (re.fullmatch(r".+_\d+", name) is not None and "_router-" not in name)


def balanced_edges(use_case, profiles):
    """Maps (producer, consumer, n, m) to whether that edge is balanced with those degrees."""
    names = list(USE_CASES[use_case]["depth"]) + USE_CASES[use_case]["others"]
    balanced = {}

    def check(spec, rows):
        for (producer, consumer), streams in rows.items():
            n, m = spec.get(producer, 1), spec.get(consumer, 1)
            if n * m == 1:
                continue
            k = len(streams)
            edge_total = sum(map(sum, streams))
            good = bad = 0
            for b in range(len(streams[0])):
                bin_total = sum(stream[b] for stream in streams)
                if bin_total == 0 or bin_total < MIN_BIN_FRACTION * edge_total:
                    continue
                if all(LOW / k <= stream[b] / bin_total <= HIGH / k for stream in streams):
                    good += 1
                else:
                    bad += 1
            key = (producer, consumer, n, m)
            balanced[key] = balanced.get(key, True) and good > bad

    spec, rows = None, {}
    for line in open(profiles):
        if line.startswith("SPEC "):
            if spec is not None:
                check(spec, rows)
            spec = {op: int(d) for op, d in (part.split("=") for part in line[5:].strip().split(","))}
            rows = {}
            continue
        match = re.match(r"FLOW \S+ \((\S+) -> (\S+)\) tuples=\[(.*)\]", line)
        if not match or not is_replica_or_sink(match.group(2), names):
            continue  # skip producer -> router streams; the router -> replica streams are checked instead
        producer, consumer = logical_name(match.group(1), names), logical_name(match.group(2), names)
        rows.setdefault((producer, consumer), []).append([int(x) for x in match.group(3).split(",")])
    if spec is not None:
        check(spec, rows)
    return balanced


def write_variants(use_case, profiles, output):
    threads = sequential_threads(use_case)
    ops = list(USE_CASES[use_case]["depth"])
    balanced = balanced_edges(use_case, profiles)
    edges = sorted({(p, c) for p, c, _, _ in balanced})

    def edges_ok(degrees):
        return all(
            p not in degrees or c not in degrees or degrees[p] * degrees[c] == 1
            or balanced.get((p, c, degrees[p], degrees[c]), False)
            for p, c in edges)

    by_count = {}

    def enumerate_degrees(i, degrees, extra):
        if i == len(ops):
            if extra > 0:
                by_count.setdefault(threads + extra, []).append(dict(degrees))
            return
        for degree in range(1, threads + 2 - extra):
            degrees[ops[i]] = degree
            if edges_ok(degrees):
                enumerate_degrees(i + 1, degrees, extra + degree - 1)
            del degrees[ops[i]]

    # Source and sinks have degree 1; set them so that their edges are checked too.
    enumerate_degrees(0, {other: 1 for other in USE_CASES[use_case]["others"]}, 0)

    rng = random.Random(SEED)
    lines = []
    for count in sorted(by_count):
        variants = by_count[count]
        chosen = variants if len(variants) <= PER_COUNT else rng.sample(variants, PER_COUNT)
        for i, degrees in enumerate(chosen):
            spec = ",".join(f"{op}={degrees[op]}" for op in ops if degrees[op] > 1)
            lines.append(f"t{count}-{i + 1}: {spec}")
    with open(output, "w") as f:
        f.write(f"""# Parallel variants of the {USE_CASES[use_case]['name']} target query scored by ScoreFidelityVariants.
# Generated by python/generate_parallel_variants.py from the profiles of ProfileParallelVariants.
# One per line, name: operator=degree,...; operators not listed have degree 1.
# The sequential variant (all degrees 1) is always scored too, as the surrogate.
# Threads are counted as source + sinks + operator replicas (routers not counted); the sequential
# query has {threads}, and variants have {threads + 1} to {2 * threads}. Variant tN-i is the i-th variant with N threads.
# A variant is allowed only if its parallelism is balanced on the original input: for every edge whose
# ends have degrees (n, m) other than (1, 1), each of its k streams (k = n*m, or max(n, m) if one end has
# degree 1) carries between {LOW}/k and {HIGH}/k of the edge's tuples in most of the time bins that hold at
# least {MIN_BIN_FRACTION:.0%} of the edge's tuples.
# For each thread count, all allowed variants are listed, or {PER_COUNT} drawn at random (Python random.Random({SEED})).
""")
        f.write("\n".join(lines) + "\n")
    print(f"Wrote {len(lines)} variants to {output}: " + ", ".join(
        f"{count} threads: {len(by_count[count])} allowed" for count in sorted(by_count)))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=["specs", "variants"])
    parser.add_argument("--use-case", required=True, choices=sorted(USE_CASES))
    parser.add_argument("--profiles", help="output of ProfileParallelVariants (variants step)")
    parser.add_argument("-o", "--output", required=True)
    args = parser.parse_args()
    if args.step == "specs":
        write_specs(args.use_case, args.output)
    else:
        if not args.profiles:
            parser.error("--profiles is required for the variants step")
        write_variants(args.use_case, args.profiles, args.output)


if __name__ == "__main__":
    main()
