"""Paired material runs. Each condition order is identical within a pair of JVMs."""
import argparse
import re
import run

CASES = "C100 C500 CA03 CG06 W06 W08".split()
MODES = ("performance", "profile")
VARIANTS = ("before", "after", "prep", "atlas", "distant", "batch", "next", "base4", "slice", "depth", "base5", "support", "shared", "composite", "base6", "manparts", "manpage", "manfast", "manlocal", "manboth", "mansend", "manfinal", "base7", "identical", "initial", "final")

if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("--batch", required=True)
    args.add_argument("--rounds", nargs="+", type=int, default=[1, 2, 3])
    args.add_argument("--modes", nargs="+", choices=MODES, default=MODES)
    args.add_argument("--variants", nargs="+", choices=VARIANTS, default=VARIANTS[:2])
    args.add_argument("--cases", nargs="+", default=CASES)
    args.add_argument("--seconds", type=int, default=30)
    args.add_argument("--warmup", type=int, default=200)
    args.add_argument("--frames", type=int, default=1000)
    args.add_argument("--embeddium", action="store_true")
    options = args.parse_args()
    if not re.fullmatch("mat[a-zA-Z0-9_-]+", options.batch):
        args.error("Use a distinct mat batch")
    for number in options.rounds:
        cases = options.cases
        if number % 3 == 2:
            cases = cases[::-1]
        elif number % 3 == 0:
            i = len(cases) // 2
            cases = cases[i:] + cases[:i]
        for mode in options.modes:
            order = options.variants
            if (mode == "profile") != (number % 2 == 0):
                order = order[::-1]
            for variant in order:
                key = f"mat-{variant}-{number}-{mode}"
                run.suite(key, " ".join(cases))
                run.execute(key, argparse.Namespace(batch=f"{options.batch}-{variant}-{number}", flex="material_"+variant,
                            suites=[key], embeddium=options.embeddium, seconds=options.seconds, warmup=options.warmup, frames=options.frames))
