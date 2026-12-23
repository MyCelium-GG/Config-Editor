"""Reads the Minecraft lines this repository builds, for the GitHub workflows.

The default line comes from gradle.properties, every other one from mc/<line>.properties.
A line may build only some loaders (loaders=fabric), for example a new Minecraft version
whose NeoForge and Forge builds are not out yet. The workflows build, test and publish
exactly what these files say, so a new line or loader needs no workflow change.

  python3 .github/lines.py matrix   GITHUB_OUTPUT: mc (lines) and smoke (line x loader);
                                    only the default line unless ALL_LINES=true
  python3 .github/lines.py line MC  GITHUB_ENV: MC_LINE, MC_VERSIONS, MC_LOADERS for one line
  python3 .github/lines.py notes    prints the "For Minecraft ..." sentence of a GitHub Release
"""
import glob
import json
import os
import re
import sys

LOADERS = ["fabric", "neoforge", "forge"]
NAMES = {"fabric": "Fabric", "forge": "Forge", "neoforge": "NeoForge"}


def read(path):
    values = {}
    with open(path, encoding="utf-8") as file:
        for raw in file:
            line = raw.strip()
            if line and not line.startswith("#") and "=" in line:
                key, value = line.split("=", 1)
                values[key.strip()] = value.strip()
    return values


BASE = read("gradle.properties")


def props(mc):
    merged = dict(BASE)
    if mc:
        merged.update(read(f"mc/{mc}.properties"))
    return merged


def loaders(values):
    listed = values.get("loaders", "")
    wanted = [part.strip() for part in listed.split(",") if part.strip()] if listed else LOADERS
    return [loader for loader in LOADERS if loader in wanted]


def lines():
    """The default line first, then mc/*.properties, newest first."""
    extra = [os.path.basename(path)[: -len(".properties")] for path in glob.glob("mc/*.properties")]
    extra.sort(key=lambda name: [int(part) for part in re.findall(r"\d+", name)], reverse=True)
    return [""] + extra


def versions(values):
    return (values.get("minecraft_versions") or values["minecraft_version"]).split()


def write(target, pairs):
    with open(os.environ[target], "a", encoding="utf-8") as out:
        for key, value in pairs:
            out.write(f"{key}={value}\n")


def matrix():
    chosen = lines() if os.environ.get("ALL_LINES") == "true" else [""]
    smoke = [{"mc": mc, "loader": loader} for mc in chosen for loader in loaders(props(mc))]
    write("GITHUB_OUTPUT", [("mc", json.dumps(chosen)), ("smoke", json.dumps(smoke))])
    print("lines:", chosen)
    print("smoke:", smoke)


def line(mc):
    values = props(mc)
    pairs = [("MC_LINE", values["minecraft_line"]),
             ("MC_VERSIONS", " ".join(versions(values))),
             ("MC_LOADERS", " ".join(loaders(values)))]
    write("GITHUB_ENV", pairs)
    for key, value in pairs:
        print(f"{key}={value}")


def joined(items):
    return items[0] if len(items) == 1 else ", ".join(items[:-1]) + " and " + items[-1]


def notes():
    """For Minecraft 26.4, 26.3, 26.2 and 26.1 (26.1-26.1.2) on Fabric, Forge and NeoForge; 26.4 on Fabric only for now."""
    all_lines = [props(mc) for mc in lines()]
    all_lines.sort(key=lambda v: [int(p) for p in re.findall(r"\d+", v["minecraft_line"])], reverse=True)
    labels = []
    for values in all_lines:
        label = values["minecraft_line"]
        found = versions(values)
        if len(found) > 1:
            label += f" ({found[0]}-{found[-1]})"
        labels.append(label)
    sentence = f"For Minecraft {joined(labels)} on Fabric, Forge and NeoForge"
    partial = [v for v in all_lines if loaders(v) != LOADERS]
    if partial:
        parts = [f"{v['minecraft_line']} on {joined([NAMES[l] for l in loaders(v)])} only for now" for v in partial]
        sentence += "; " + "; ".join(parts)
    print(sentence + ".")


if __name__ == "__main__":
    command = sys.argv[1] if len(sys.argv) > 1 else ""
    if command == "matrix":
        matrix()
    elif command == "line":
        line(sys.argv[2] if len(sys.argv) > 2 else "")
    elif command == "notes":
        notes()
    else:
        sys.exit(__doc__)
