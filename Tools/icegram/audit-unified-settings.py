"""Inventory real preference declarations, UI references and runtime consumers."""
import argparse
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
OWNERS = {
    "icegram": JAVA / "org/icegram/messenger/IcegramConfig.java",
    "icecore": JAVA / "org/icegram/messenger/icecore/IcecoreConfig.java",
    "exteraconfig": JAVA / "com/exteragram/messenger/ExteraConfig.kt",
    "xray_automation": JAVA / "org/icegram/messenger/xray/XrayAutomationSettings.java",
    "mainconfig": JAVA / "org/telegram/messenger/SharedConfig.java",
    "userconfig/account": JAVA / "org/telegram/messenger/UserConfig.java",
}


def inventory():
    declarations = []
    for store, path in OWNERS.items():
        source = path.read_text()
        for number, line in enumerate(source.splitlines(), 1):
            delegate = re.search(r"var\s+(\w+)\s+by\s+(\w+Pref)\((.*)", line)
            getter = re.search(r'get(Boolean|Int|Long|Float|String|StringSet)\("([^"]+)"\s*,\s*(.*)', line)
            option = re.match(r'\s+(\w+)\("(\w+)", R.string.', line)
            if delegate:
                name, kind, default = delegate.groups()
                explicit = re.search(r',\s*"([^"]+)"', default)
                key = explicit.group(1) if explicit else name
            elif getter:
                kind, key, default = getter.groups()
                name = key
            elif option and store == "icecore":
                name, category = option.groups()
                key, kind, default = name, "Boolean", "false; group=" + category
            else:
                continue
            declarations.append([store, key, kind, default.strip().replace("\t", " "),
                                 str(path.relative_to(ROOT)) + ":" + str(number), name])
    needed_tokens = {entry[5] for entry in declarations}
    icegram_methods = {}
    for match in re.finditer(r"public static [^{]+?\s+(\w+)\([^)]*\)\s*\{(.*?)(?=\n    (?:public|private|static)|\Z)", OWNERS["icegram"].read_text(), re.S):
        for entry in declarations:
            if entry[0] == "icegram" and '"' + entry[1] + '"' in match.group(2):
                icegram_methods.setdefault(entry[1], set()).add(match.group(1))
                needed_tokens.add(match.group(1))
    references = {}
    for path in JAVA.rglob("*"):
        if path.suffix not in (".java", ".kt"):
            continue
        for number, line in enumerate(path.read_text(errors="replace").splitlines(), 1):
            for token in set(re.findall(r"\b\w+\b", line)) & needed_tokens:
                references.setdefault(token, set()).add((path, number))
    rows = []
    for store, key, kind, default, declaration, name in declarations:
        names = {name}
        if store == "icegram":
            names.update(icegram_methods.get(key, set()))
        ui, consumers = set(), set()
        for path, number in set().union(*(references.get(token, set()) for token in names)):
            if path == OWNERS[store]:
                continue
            reference = str(path.relative_to(ROOT)) + ":" + str(number)
            if "/preferences/" in str(path) or re.search(r"(SettingsActivity|PreferencesActivity)", path.name):
                ui.add(reference)
            else:
                consumers.add(reference)
        def bounded_references(values):
            ordered = sorted(values)
            return "; ".join(ordered[:12]) + (f"; ... (+{len(ordered) - 12} references)" if len(ordered) > 12 else "")
        rows.append((store, key, kind, default, declaration, bounded_references(ui), bounded_references(consumers)))
    return sorted(set(rows))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    lines = ["store\tkey\ttype\tdefault_or_expression\tdeclaration\tui_and_handlers\truntime_consumers"]
    lines.extend("\t".join(row) for row in inventory())
    report = "\n".join(lines) + "\n"
    if args.output:
        args.output.write_text(report)
    else:
        print(report, end="")
