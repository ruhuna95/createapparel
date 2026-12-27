"""Run the flexible garment comparison in paired Minecraft JVMs."""
import argparse
import re
import run

CASES = "C100 C500 CA01F CA03 CA04 CA05 CA10 CG06 DM_32_layer W06 W08".split()
MODES = ("performance", "profile")


def cases(round_number):
    if round_number == 2:
        return CASES[::-1]
    if round_number == 3:
        return CASES[5:] + CASES[:5]
    return CASES


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--batch", default="flex1")
    parser.add_argument("--rounds", nargs="+", type=int, default=[1, 2, 3])
    parser.add_argument("--modes", nargs="+", choices=MODES, default=MODES)
    parser.add_argument("--variants", nargs="+", choices=("off", "on", "mesh", "verify"), default=["off", "mesh", "on"])
    parser.add_argument("--cases", nargs="+")
    parser.add_argument("--seconds", type=int, default=30)
    parser.add_argument("--warmup", type=int, default=200)
    parser.add_argument("--frames", type=int, default=1000)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", args.batch):
        parser.error("Invalid batch")
    for number in args.rounds:
        for mode in args.modes:
            variants = list(args.variants)
            offset = (number - 1) % len(variants)
            variants = variants[-offset:] + variants[:-offset]
            if mode == "profile":
                variants.reverse()
            for variant in variants:
                key = f"flex-{variant}-{number}-{mode}"
                run.suite(key, " ".join(args.cases or cases(number)))
                options = argparse.Namespace(batch=f"{args.batch}-{variant}-{number}", flex=variant, suites=[key],
                                             seconds=args.seconds, warmup=args.warmup, frames=args.frames)
                run.execute(key, options)
