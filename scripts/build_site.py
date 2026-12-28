#!/usr/bin/env python3
"""Build the presentation site in five languages from docs/, with the standard library only."""

from __future__ import annotations

import html
import json
import re
import shutil
from pathlib import Path
from string import Template

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs"
OUTPUT = ROOT / "build" / "site"
BASE_URL = "https://simon-verbois.github.io/shokz-filler-android/"
LANGUAGES = {"en": "English", "fr": "Français", "nl": "Nederlands", "de": "Deutsch", "es": "Español"}


def path(language: str) -> str:
    return "" if language == "en" else f"{language}/"


def picker(language: str, label: str) -> str:
    prefix = "./" if language == "en" else "../"
    links = "".join(
        f'<li><a href="{prefix}{path(code)}" lang="{code}" hreflang="{code}"'
        + (' aria-current="page"' if code == language else "")
        + f">{name}</a></li>"
        for code, name in LANGUAGES.items()
    )
    summary = html.escape(f"{label}: {LANGUAGES[language]}")
    return (
        f'<details class="language-picker"><summary aria-label="{summary}">'
        f"{LANGUAGES[language]}</summary><ul>{links}</ul></details>"
    )


def main() -> None:
    template = Template((SOURCE / "site-template.html").read_text(encoding="utf-8"))
    catalogues = {
        code: json.loads((SOURCE / "locales" / f"{code}.json").read_text(encoding="utf-8"))
        for code in LANGUAGES
    }
    for code, catalogue in catalogues.items():
        if set(catalogue) != set(catalogues["en"]) or not all(catalogue.values()):
            raise SystemExit(f"Incomplete or stale {code} translation")
    alternates = "\n    ".join(
        f'<link rel="alternate" hreflang="{code}" href="{BASE_URL}{path(code)}">'
        for code in LANGUAGES
    )

    shutil.rmtree(OUTPUT, ignore_errors=True)
    OUTPUT.mkdir(parents=True)
    shutil.copyfile(SOURCE / "styles.css", OUTPUT / "styles.css")
    for folder in ("assets", "screenshots"):
        shutil.copytree(SOURCE / folder, OUTPUT / folder)
    for code, catalogue in catalogues.items():
        page = template.substitute(
            catalogue,
            lang=code,
            root="" if code == "en" else "../",
            canonical=BASE_URL + path(code),
            alternates=alternates,
            picker=picker(code, catalogue["language"]),
        )
        target = OUTPUT / path(code) / "index.html"
        target.parent.mkdir(exist_ok=True)
        target.write_text(page, encoding="utf-8")
        for reference in re.findall(r'(?:src|href)="([^":#]+)"', page):
            if not (target.parent / reference).exists() and not reference.endswith("/"):
                raise SystemExit(f"Missing file in the {code} page: {reference}")
    print(f"Site built in {OUTPUT}")


if __name__ == "__main__":
    main()
