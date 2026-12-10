#!/usr/bin/env python3
"""Plots how the fidelity of solutions degrades over parallel variants of the target query, as scored by
usecase.analysis.ScoreFidelityVariants.

For each solution and each thread count, the degradation is the lowest fidelity over the variants with
that count (named tN-i) minus the fidelity on the sequential target query (fidelity_sequential, the
surrogate used by the search). The plot shows, against the extra threads relative to the sequential
query, the median degradation over the solutions as a line and the Q1-Q3 range as a band; the sequential
query is the point (0, 0).

With --write-csv it also writes the plotted values next to the output (.csv extension), with columns
extra_threads (percent of the sequential query's threads, rounded), median, q1 and q3.
"""

import argparse
import csv
import os
import re
import statistics
import tempfile
from pathlib import Path

from ranked_solution_io import raise_csv_field_size_limit

PLOT_CACHE_DIR = Path(tempfile.gettempdir()) / "shield-python-plot-cache"
PLOT_CACHE_DIR.mkdir(parents=True, exist_ok=True)
os.environ.setdefault("XDG_CACHE_HOME", str(PLOT_CACHE_DIR))
os.environ.setdefault("MPLCONFIGDIR", str(PLOT_CACHE_DIR / "matplotlib"))

VARIANT_COLUMN = re.compile(r"fidelity_t(\d+)-\d+")


def read_degradations(csv_path: Path) -> list[tuple[int, list[float]]]:
    """Returns (extra threads in percent, degradation of each solution) per thread count, sequential first."""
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
    points = [(0, [0.0] * len(rows))]
    for threads in sorted(by_threads):
        percent = round(100 * (threads - sequential_threads) / sequential_threads)
        degradations = [
            min(float(row[column]) for column in by_threads[threads]) - float(row["fidelity_sequential"])
            for row in rows
        ]
        points.append((percent, degradations))
    return points


def summarize(values: list[float]) -> tuple[float, float, float]:
    """Returns the median, Q1 and Q3 of the values."""
    q1, median, q3 = statistics.quantiles(values, n=4, method="inclusive")
    return median, q1, q3


def write_points_csv(points: list[tuple[int, list[float]]], output_path: Path) -> Path:
    csv_path = output_path.with_suffix(".csv")
    csv_path.parent.mkdir(parents=True, exist_ok=True)
    with csv_path.open("w", newline="") as file:
        writer = csv.writer(file)
        writer.writerow(["extra_threads", "median", "q1", "q3"])
        for percent, values in points:
            writer.writerow([percent, *(f"{value:.12g}" for value in summarize(values))])
    return csv_path


def plot(csv_path: Path, output_path: Path, write_csv: bool) -> None:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    points = read_degradations(csv_path)
    x = [percent for percent, _ in points]
    median, q1, q3 = zip(*(summarize(values) for _, values in points))
    figure, ax = plt.subplots(figsize=(max(4.0, 0.04 * max(x) + 1.5), 3.6))
    ax.fill_between(x, q1, q3, alpha=0.3)
    ax.plot(x, median, marker="o")
    ax.set_xlabel("extra threads (%)")
    ax.set_ylabel("fidelity degradation")
    ax.grid(linewidth=0.4, alpha=0.35)
    figure.tight_layout()
    output_path.parent.mkdir(parents=True, exist_ok=True)
    figure.savefig(output_path, dpi=200)
    plt.close(figure)

    print(f"Plotted the degradation of {len(points[0][1])} solutions at {len(points)} thread counts from {csv_path}")
    print(f"Wrote plot to {output_path}")
    if write_csv:
        print(f"Wrote plot data to {write_points_csv(points, output_path)}")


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
