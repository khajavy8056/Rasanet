#!/usr/bin/env python3
"""
Cheap source-tree sanity checks for CI.

None of this needs a Gradle daemon, an Android SDK or a compiler, and every check
here catches a mistake that otherwise costs a full APK build to discover:

  * a Kotlin/Java file with no `package` line, or one that does not match its
    directory — the compiler then reports a cascade of "Unresolved reference"
    errors in *other* files, which is what makes this failure expensive to read;
  * a leftover reference to the pre-rebrand package/name — the rebrand renamed
    both, and a straggler compiles into the wrong namespace or a 404 URL;
  * a resource referenced from code that does not exist on disk.

Usage:  python3 tools/check-sources.py
Exit:   0 clean, 1 problems found
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC_ROOTS = [ROOT / "app/src/main/java", ROOT / "app/src/test/java"]
RES = ROOT / "app/src/main/res"

problems = []


def rel(path):
    return path.relative_to(ROOT)


# --- 1. package statements --------------------------------------------------
for root in SRC_ROOTS:
    for path in sorted(root.rglob("*")):
        if path.suffix not in (".kt", ".java") or not path.is_file():
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        match = re.search(r"^\s*package\s+([\w.]+)", text, re.M)
        if not match:
            problems.append(f"{rel(path)}: no package declaration")
            continue
        declared = match.group(1)
        expected = ".".join(path.parent.relative_to(root).parts)
        if declared != expected:
            problems.append(
                f"{rel(path)}: package {declared} does not match its directory ({expected})")

# --- 2. pre-rebrand leftovers ----------------------------------------------
LEFTOVERS = [
    ("com.msnguard", "old package"),
    ("com/msnguard", "old package path"),
    ("MsnGuard", "old class prefix"),
    ("msnguard_", "old resource prefix"),
    ("MSN-GUARD", "old product name"),
    ("mbm110/MSN", "old repository URL"),
]
TEXT_SUFFIXES = {".kt", ".java", ".xml", ".kts", ".c", ".h", ".cpp", ".rs", ".md",
                 ".yml", ".py", ".sh", ".toml", ".json", ".properties"}
# Files that legitimately talk about the upstream project by name.
ALLOW = {
    "README.md", "README.en.md", "DESIGN.md", "NOTICE.md", "CONTRIBUTING.md",
    "app/src/main/java/com/rasanet/vpn/IdentityRelayClient.kt",   # relay hostnames
    "app/src/main/java/com/rasanet/vpn/Strings.kt",               # attribution copy
    "app/src/main/java/com/rasanet/vpn/RussianStrings.kt",        # attribution copy
    "app/src/main/java/com/rasanet/vpn/MainActivity.kt",          # donate sentence
    "app/src/main/java/com/rasanet/vpn/PrismDialView.kt",         # history comment
    "tools/check-sources.py",                                     # this list
}
for path in sorted(ROOT.rglob("*")):
    if not path.is_file() or path.suffix not in TEXT_SUFFIXES:
        continue
    if any(part in (".git", "core/quiche", "build", "__pycache__") for part in path.parts):
        continue
    if str(rel(path)) in ALLOW:
        continue
    text = path.read_text(encoding="utf-8", errors="replace")
    for needle, what in LEFTOVERS:
        if needle in text:
            problems.append(f"{rel(path)}: {what} ({needle!r})")

# --- 3. drawable references -------------------------------------------------
have = {p.stem for p in RES.rglob("*") if p.is_file()}
refs = set()
for path in (ROOT / "app/src/main").rglob("*"):
    if path.suffix not in (".kt", ".java", ".xml"):
        continue
    text = path.read_text(encoding="utf-8", errors="replace")
    # `android.R.drawable.*` are framework icons, not ours.
    refs |= set(re.findall(r"(?<!android\.)R\.drawable\.(\w+)", text))
    refs |= set(re.findall(r"@drawable/(\w+)", text))
    refs |= set(re.findall(r"@mipmap/(\w+)", text))
for ref in sorted(refs):
    if ref not in have:
        problems.append(f"missing resource: {ref}")

# --- 4. connection modes -----------------------------------------------------
# A mode is a profile, and its preset is a map of preference keys written as
# string literals. Two mistakes there cost a full build or, worse, ship silently:
# a mode whose name drifts out of order with Profiles.NAMES (so the chip switches
# to the wrong profile) and a preset key that no other file ever reads (so the
# setting looks applied and is not).
MODES = ROOT / "app/src/main/java/com/rasanet/vpn/Modes.kt"
PROFILES = ROOT / "app/src/main/java/com/rasanet/vpn/Profiles.kt"
if MODES.is_file() and PROFILES.is_file():
    modes_text = MODES.read_text(encoding="utf-8", errors="replace")
    profiles_text = PROFILES.read_text(encoding="utf-8", errors="replace")

    mode_labels = re.findall(r'enLabel = "([^"]+)"', modes_text)
    names_block = re.search(r"val NAMES = arrayOf\((.*?)\)", profiles_text, re.S)
    profile_names = re.findall(r'"([^"]+)"', names_block.group(1)) if names_block else []
    if mode_labels and profile_names and mode_labels != profile_names:
        problems.append(
            "Modes.kt enLabel order does not match Profiles.NAMES: "
            f"{mode_labels} vs {profile_names}"
        )

    # Every preset key must be read somewhere else in the tree.
    preset_keys = set(re.findall(r'P_[A-Z_]+ = "([^"]+)"', modes_text))
    others = "\n".join(
        p.read_text(encoding="utf-8", errors="replace")
        for p in (ROOT / "app/src/main/java").rglob("*.kt")
        if p.name != "Modes.kt"
    )
    for key in sorted(preset_keys):
        if f'"{key}"' not in others:
            problems.append(
                f"Modes.kt: preset key {key!r} is not read by any other file"
            )

if problems:
    print(f"{len(problems)} problem(s):", file=sys.stderr)
    for problem in problems:
        print(f"  - {problem}", file=sys.stderr)
    sys.exit(1)

print("source tree looks consistent")
