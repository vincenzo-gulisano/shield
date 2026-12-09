#!/usr/bin/env python3
"""Plots the fidelity of solutions over parallel variants of the target query, as written by
usecase.analysis.ScoreFidelityVariants: one box per thread count, pooling all variants with that
count (named tN-i) over all solutions, after the sequential target query (fidelity_sequential).

With --write-csv it also writes the plotted values next to the output (.csv extension), one column per
box: seq for the sequential query, then pX for the thread counts with X% more threads than the
sequential query (rounded). Two last columns, position (1 for the first box) and min, hold the minimum
of each box (the worst case over its variants and solutions). Columns have different lengths; shorter
ones are padded with nan.
"""

import argparse
import csv
import os
import re
import tempfile
from pathlib import Path

from ranked_solution_io import raise_csv_field_size_limit

PLOT_CACHE_DIR = Path(tempfile.gettempdir()) / "shield-python-plot-cache"
PLOT_CACHE_DIR.mkdir(parents=True, exist_ok=True)
os.environ.setdefault("XDG_CACHE_HOME", str(PLOT_CACHE_DIR))
os.environ.setdefault("MPLCONFIGDIR", str(PLOT_CACHE_DIR / "matplotlib"))

VARIANT_COLUMN = re.compile(r"fidelity_t(\d+)-\d+")


def read_boxes(csv_path: Path) -> list[tuple[str, list[float]]]:
    """Returns (column name, values) per box: the sequential query, then each thread count."""
    raise_csv_field_size_limit()
    with csv_path.open(newline="") as file:
        rows = list(csv.DictReader(file))
    if not rows:
        raise ValueError(f"No rows in {csv_path}")
    by_threads: dict[int, list[str]] = {}
    for column in rows[0]:
        match = VARIANT_COLUMN.fullmatch(column)
        if match:
            by_threads.setdefault(int(match.group(1)), []).append(column)
    if not by_threads:
        raise ValueError(f"No variant columns (fidelity_tN-i) in {csv_path}")
    # Variants start one thread above the sequential query.
    sequential_threads = min(by_threads) - 1
    boxes = [("seq", [float(row["fidelity_sequential"]) for row in rows])]
    for threads in sorted(by_threads):
        percent = round(100 * (threads - sequential_threads) / sequential_threads)
        values = [float(row[column]) for column in by_threads[threads] for row in rows]
        boxes.append((f"p{percent}", values))
    return boxes


def write_boxes_csv(boxes: list[tuple[str, list[float]]], output_path: Path) -> Path:
    csv_path = output_path.with_suffix(".csv")
    csv_path.parent.mkdir(parents=True, exist_ok=True)
    columns = [(name, [f"{value:.12g}" for value in values]) for name, values in boxes]
    columns.append(("position", [str(position) for position in range(1, len(boxes) + 1)]))
    columns.append(("min", [f"{min(values):.12g}" for _, values in boxes]))
    length = max(len(values) for _, values in columns)
    with csv_path.open("w", newline="") as file:
        writer = csv.writer(file)
        writer.writerow([name for name, _ in columns])
        for i in range(length):
            writer.writerow([values[i] if i < len(values) else "nan" for _, values in columns])
    return csv_path


def tick_label(name: str) -> str:
    return "seq." if name == "seq" else f"+{name[1:]}%"


def plot(csv_path: Path, output_path: Path, write_csv: bool) -> None:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    boxes = read_boxes(csv_path)
    figure, ax = plt.subplots(figsize=(max(4.0, 0.55 * len(boxes) + 1.5), 3.6))
    ax.boxplot([values for _, values in boxes], tick_labels=[tick_label(name) for name, _ in boxes], showfliers=True)
    ax.scatter(range(1, len(boxes) + 1), [min(values) for _, values in boxes], marker="x", color="black", zorder=3)
    ax.set_xlabel("extra threads")
    ax.set_ylabel("fidelity")
    ax.grid(axis="y", linewidth=0.4, alpha=0.35)
    figure.tight_layout()
    output_path.parent.mkdir(parents=True, exist_ok=True)
    figure.savefig(output_path, dpi=200)
    plt.close(figure)

    print(f"Plotted {len(boxes)} boxes from {csv_path}: " + ", ".join(
        f"{tick_label(name)} ({len(values)} values)" for name, values in boxes))
    print(f"Wrote plot to {output_path}")
    if write_csv:
        print(f"Wrote plot data to {write_boxes_csv(boxes, output_path)}")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--csv", type=Path, required=True, help="Output CSV of ScoreFidelityVariants.")
    parser.add_argument("-o", "--output", type=Path, required=True, help="Output PDF path.")
    parser.add_argument(
        "--write-csv",
        action="store_true",
        help="Also write the plotted values next to the output using a .csv extension.",
    )
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    plot(args.csv, args.output, args.write_csv)


if __name__ == "__main__":
    main()
