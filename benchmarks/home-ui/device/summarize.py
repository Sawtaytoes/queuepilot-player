"""Medians and ranges over all runs, and the decision rule that was fixed before the runs.

    python3 summarize.py <raw directory> <evidence.json>

The raw directory holds side/ and comp/, and may hold the follow-up passes: stalls/ (thread
blocking), video/ (recordings of held scrolling), profile/ (Compose with only its baseline
profile), and pilot/ (the React Native lists that were tried first).
"""

import json
import statistics
import sys
from pathlib import Path

import analyze
import blanks

STATES = {"side": "sideloaded", "comp": "compiled"}
# How much worse than Compose React Native may be, compiled.
RULE = [
    ("p95", "p95 frame time", 3, "ms"),
    ("over16", "frames over 16.7 ms", 3, "points"),
    ("ring95", "p95 key to ring", 17, "ms"),
    ("posters", "cold start to first posters", 500, "ms"),
    ("pssOpen", "PSS on open", 60, "MB"),
    ("pssAfter", "PSS after full scroll", 60, "MB"),
]


def spread(runs, part, key):
    values = [run[part][key] if part == "all" else run["scenes"][part][key] for run in runs]
    values = [value for value in values if value is not None]
    if not values:
        return None
    return {
        "median": round(statistics.median(values), 1),
        "min": round(min(values), 1),
        "max": round(max(values), 1),
        "runs": len(values),
    }


def collect(raw):
    runs = {}
    for folder, state in STATES.items():
        for path in sorted((raw / folder).glob("*.start")):
            name = path.name[:-6]
            runs.setdefault((app_of(name), state), []).append(analyze.read_run(raw / folder, name))
    return runs


def app_of(name):
    return name.rsplit("-", 1)[1]


def thread_blocking(directory):
    return [
        {
            "run": name,
            "app": app_of(name),
            "scene": scene,
            "main": numbers["mainStalls"],
            "javaScript": numbers["jsStalls"],
        }
        for name in names_in(directory)
        for scene, numbers in analyze.read_run(directory, name)["scenes"].items()
    ]


def names_in(directory):
    return sorted(path.name[:-6] for path in directory.glob("*.start"))


def follow_ups(raw):
    recordings = [blanks.scan(path) for path in sorted((raw / "video").glob("*.mp4"))]
    return {
        "threadBlocking": thread_blocking(raw / "stalls"),
        "heldScrollRecordings": recordings,
        "composeWithBaselineProfileOnly": [
            analyze.read_run(raw / "profile", name) for name in names_in(raw / "profile")
        ],
        "reactNativePilots": [
            analyze.read_run(raw / "pilot", name) for name in names_in(raw / "pilot")
        ],
    }


def write(path, evidence):
    """One line for each run, so the file stays readable and short."""
    lines = []
    for key, value in evidence.items():
        text = ",\n  ".join(json.dumps(row) for row in value) if isinstance(value, list) else None
        lines.append(
            f"{json.dumps(key)}: " + (json.dumps(value) if text is None else f"[\n  {text}\n]")
        )
    path.write_text("{\n" + ",\n".join(lines) + "\n}\n")


def main():
    raw = Path(sys.argv[1])
    runs = collect(raw)
    summary = {}
    for (app, state), of_app in sorted(runs.items()):
        parts = {"all": of_app[0]["all"], **of_app[0]["scenes"]}
        summary.setdefault(app, {})[state] = {
            part: {
                key: spread(of_app, part, key)
                for key, value in numbers.items()
                if not isinstance(value, dict) and not key.endswith("Stalls")
            }
            for part, numbers in parts.items()
        }
    rule = []
    react, compose = summary["rn"]["compiled"]["all"], summary["compose"]["compiled"]["all"]
    for key, label, limit, unit in RULE:
        worse = round(react[key]["median"] - compose[key]["median"], 1)
        rule.append(
            {
                "line": label,
                "limit": limit,
                "unit": unit,
                "reactNative": react[key]["median"],
                "compose": compose[key]["median"],
                "worseBy": worse,
                "isPass": worse <= limit,
            }
        )
        print(
            f"{label}: RN {react[key]['median']}, Compose {compose[key]['median']}, "
            f"worse by {worse} {unit}, limit {limit}: {'pass' if worse <= limit else 'FAIL'}"
        )
    follow = follow_ups(raw)
    if follow["heldScrollRecordings"]:
        blank = {
            app: sum(
                row["missing"] + row["placeholder"]
                for row in follow["heldScrollRecordings"]
                if f"-{app}." in row["recording"]
            )
            for app in ("rn", "compose")
        }
        rule.append(
            {
                "line": "recorded frames with a blank card",
                "limit": 0,
                "unit": "frames",
                "reactNative": blank["rn"],
                "compose": blank["compose"],
                "worseBy": blank["rn"] - blank["compose"],
                "isPass": blank["rn"] <= blank["compose"],
            }
        )
        print(f"recorded frames with a blank card: {blank}")
    for part in ("all", "vertical", "singles", "held", "mixed", "app-home", "app-grid"):
        for app, states in summary.items():
            for state, parts in states.items():
                if part in parts:
                    print(
                        part,
                        app,
                        state,
                        " ".join(
                            f"{key}={value['median']}[{value['min']}-{value['max']}]"
                            for key, value in parts[part].items()
                            if value
                        ),
                    )
    evidence = {
        "summary": summary,
        "decisionRule": rule,
        "runs": [
            {"app": app, "state": state, **run}
            for (app, state), of_app in sorted(runs.items())
            for run in of_app
        ],
        **follow,
    }
    write(Path(sys.argv[2]), evidence)


if __name__ == "__main__":
    main()
