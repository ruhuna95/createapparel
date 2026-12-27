"""Paired display runs. Each condition order is identical within a pair of JVMs."""
import argparse
import re
import run

CASES = "DR_32_empty DR_32_max DR_128 DR_128_manual DR_128_sale DR_1_tag_sale DH_128 DX_128 W06 W08".split()
MODES = ("performance", "profile")
VARIANTS = ("before", "after")

if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("--batch", required=True)
    args.add_argument("--rounds", nargs="+", type=int, default=[1, 2, 3])
    args.add_argument("--modes", nargs="+", choices=MODES, default=MODES)
    args.add_argument("--variants", nargs="+", choices=VARIANTS, default=VARIANTS)
    args.add_argument("--cases", nargs="+", default=CASES)
    args.add_argument("--seconds", type=int, default=30)
    args.add_argument("--warmup", type=int, default=200)
    args.add_argument("--frames", type=int, default=1000)
    options = args.parse_args()
    if not re.fullmatch("rack[a-zA-Z0-9_-]+", options.batch):
        args.error("Use a distinct rack batch")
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
                key = f"rack-{variant}-{number}-{mode}"
                run.suite(key, " ".join(cases))
                run.execute(key, argparse.Namespace(batch=f"{options.batch}-{variant}-{number}", flex="rack_"+variant,
                            suites=[key], seconds=options.seconds, warmup=options.warmup, frames=options.frames))
