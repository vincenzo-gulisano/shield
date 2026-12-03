#!/usr/bin/env python3

import argparse
import csv
import os
import tempfile
from dataclasses import dataclass
from pathlib import Path

from ranked_solution_io import raise_csv_field_size_limit, required_float, sniff_dialect


PLOT_CACHE_DIR = Path(tempfile.gettempdir()) / "shield-python-plot-cache"
PLOT_CACHE_DIR.mkdir(parents=True, exist_ok=True)
os.environ.setdefault("XDG_CACHE_HOME", str(PLOT_CACHE_DIR))
os.environ.setdefault("MPLCONFIGDIR", str(PLOT_CACHE_DIR / "matplotlib"))


# The search scored these individuals with dispersion (configuration B); the
# rescoring tool scored them again with top-k containment.
REQUIRED_COLUMNS = {"privacy", "rescored_privacy"}

BOX_COLORS = ["#4c78a8", "#f58518"]


@dataclass(frozen=True)
class RescoredIndividual:
    dispersion: float
    top_k_containment: float


def read_rescored_rows(csv_path: Path) -> list[RescoredIndividual]:
    raise_csv_field_size_limit()
    dialect = sniff_dialect(csv_path)
    rows = []
    with csv_path.open(newline="") as file:
        reader = csv.DictReader(file, dialect=dialect)
        fieldnames = {name.strip() for name in reader.fieldnames or []}
        missing_columns = sorted(REQUIRED_COLUMNS - fieldnames)
        if missing_columns:
            raise ValueError(f"{csv_path} is missing required columns: {', '.join(missing_columns)}")

        for raw_row in reader:
            row = {
                key.strip(): (value or "").strip()
                for key, value in raw_row.items()
                if key is not None
            }
            rows.append(
                RescoredIndividual(
                    dispersion=required_float(row, "privacy", csv_path),
                    top_k_containment=required_float(row, "rescored_privacy", csv_path),
                )
            )
    return rows


def output_csv_path(output_path: Path) -> Path:
    return output_path.with_suffix(".csv")


def write_plot_points_csv(individuals: list[RescoredIndividual], output_path: Path) -> Path:
    csv_path = output_csv_path(output_path)
    csv_path.parent.mkdir(parents=True, exist_ok=True)
    with csv_path.open("w", newline="") as file:
        writer = csv.DictWriter(file, fieldnames=["dispersion", "top_k_containment"])
        writer.writeheader()
        for item in individuals:
            writer.writerow({
                "dispersion": f"{item.dispersion:.12g}",
                "top_k_containment": f"{item.top_k_containment:.12g}",
            })
    return csv_path


def plot_scores(individuals: list[RescoredIndividual], output_path: Path, write_csv: bool, log_y: bool) -> None:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    if not individuals:
        raise ValueError("No rescored individuals to plot")

    values = [
        [item.dispersion for item in individuals],
        [item.top_k_containment for item in individuals],
    ]
    if log_y and any(value <= 0.0 for group in values for value in group):
        raise ValueError("Cannot use a log y-axis with non-positive privacy scores; pass --no-log-y")

    figure, ax = plt.subplots(figsize=(6.5, 4.2))
    boxes = ax.boxplot(
        values,
        tick_labels=["Dispersion", "Top-k containment"],
        patch_artist=True,
        showfliers=True,
    )
    for patch, color in zip(boxes["boxes"], BOX_COLORS):
        patch.set_facecolor(color)
        patch.set_alpha(0.55)
    ax.set_title("Privacy of the same B solutions under both metrics")
    ax.set_ylabel("privacy")
    if log_y:
        ax.set_yscale("log")
        ax.set_ylim(min(value for group in values for value in group) * 0.8, 1.02)
    else:
        ax.set_ylim(-0.02, 1.02)
    ax.grid(axis="y", linewidth=0.4, alpha=0.35)

    figure.tight_layout()
    output_path.parent.mkdir(parents=True, exist_ok=True)
    figure.savefig(output_path, dpi=200)
    plt.close(figure)

    written_csv_path = write_plot_points_csv(individuals, output_path) if write_csv else None
    print(f"Plotted {len(individuals)} individuals under dispersion and top-k containment")
    print(f"Wrote plot to {output_path}")
    if written_csv_path is not None:
        print(f"Wrote plot data to {written_csv_path}")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description=(
            "Plot the privacy of ranked solutions under the dispersion score they "
            "were searched with and the top-k containment score assigned by "
            "usecase.analysis.RescoreIndividuals."
        )
    )
    parser.add_argument(
        "--csvs",
        nargs="+",
        type=Path,
        required=True,
        help="Input rescored CSV files.",
    )
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        required=True,
        help="Output PDF path, for example outputs/rescored_privacy.pdf.",
    )
    parser.add_argument(
        "--write-csv",
        action="store_true",
        help="Also write the plotted privacy values next to the output using a .csv extension.",
    )
    parser.add_argument(
        "--log-y",
        action=argparse.BooleanOptionalAction,
        default=False,
        help="Use a log-scaled y-axis. Default: false.",
    )
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    individuals = [item for csv_path in args.csvs for item in read_rescored_rows(csv_path)]
    plot_scores(individuals, args.output, args.write_csv, args.log_y)


if __name__ == "__main__":
    main()
