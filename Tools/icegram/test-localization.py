"""Validate the generated locale catalog used by IceGram screens, without Android."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "TMessagesProj/src/main"
CATALOG_FILES = ("strings.xml", "icegram.xml", "extera.xml", "icecore.xml", "unified_settings.xml")
SCREENS = (
    "IcegramFeaturesPreferencesActivity", "IcegramStatisticsActivity",
    "IcecorePreferencesActivity", "IcecoreMonitorActivity",
    "MemoryDownloadsPreferencesActivity", "SmartMediaExceptionsActivity",
    "XrayPreferencesActivity", "XrayAutomationPreferencesActivity", "XrayLicensesActivity",
    "ProfileGiftArchiveActivity", "DeletedMessagesActivity", "DeletedChatArchiveActivity",
    "MessageHistoryActivity", "MessageHistoryExceptionsActivity",
    "MainPreferencesActivity", "IcegramPrivacyPreferencesActivity", "AyugramPreferencesActivity",
    "IcegramCategoryPreferencesActivity", "IcegramSettingsSearchActivity", "IcecoreLabPreferencesActivity",
)


def main():
    catalogs = {}
    for locale in ("values", "values-ru"):
        catalogs[locale] = {}
        origins = {}
        for filename in CATALOG_FILES:
            for element in ET.parse(MAIN / "res" / locale / filename).getroot():
                if element.tag == "string":
                    name = element.get("name")
                    assert name not in origins, f"{locale}/{name}: duplicate resource in {origins.get(name)} and {filename}"
                    origins[name] = filename
                    catalogs[locale][name] = element
    references = set()
    sources = list((MAIN / "java/org/icegram").rglob("*.java"))
    sources += [MAIN / "java/com/exteragram/messenger/preferences" / (name + ".kt") for name in SCREENS]
    for path in sources:
        source = path.read_text()
        references.update(re.findall(r"\bR\.string\.(\w+)", source))
        assert not re.search(r'(?<![\w.])(?:LocaleController\.)?getString\(\s*(?:null|""|0)\s*[,)]', source), path
        for key in re.findall(r'(?<![\w.])(?:LocaleController\.)?getString\(\s*"([^"]+)"', source):
            references.add(key)
    for path in (MAIN / "java").rglob("*"):
        if path.suffix in (".java", ".kt"):
            references.update(re.findall(r"\bR\.string\.(Icegram\w+)", path.read_text()))
    for key in sorted(references):
        assert key in catalogs["values"], f"{key}: absent from generated English catalog"
        if catalogs["values"][key].get("translatable") == "false":
            continue
        assert key in catalogs["values-ru"], f"{key}: absent from generated Russian catalog"
        for locale in catalogs:
            value = "".join(catalogs[locale][key].itertext()).strip()
            assert value and "LOC_ERR" not in value, (locale, key)
        placeholders = lambda element: sorted(re.findall(r"%[0-9]+\$[dsf]", "".join(element.itertext())))
        assert placeholders(catalogs["values"][key]) == placeholders(catalogs["values-ru"][key]), key
    plugin = (ROOT / "buildSrc/src/main/kotlin/org/telegram/plugin/TelegramBuildAppPlugin.kt").read_text()
    for filename in CATALOG_FILES:
        assert '"' + filename + '"' in plugin, filename
    print(f"PASS: {len(references)} generated EN/RU locale keys; {len(sources)} feature sources; no empty/null keys")


if __name__ == "__main__":
    main()
