#!/usr/bin/env python3
"""Repeatable asset import script for WatchField from ./_ref/Dogfield."""

from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parent.parent
DOGFIELD = ROOT / "_ref" / "Dogfield" / "public"
PROTOCOL_RES = ROOT / "protocol" / "src" / "main" / "resources"
APP_ASSETS = ROOT / "app" / "src" / "main" / "assets"

AUDIO_FILES = [
    "click.mp3",
    "select-item.mp3",
    "cancel-item.mp3",
    "command.mp3",
    "hit.mp3",
    "miss.mp3",
    "block.mp3",
    "reflect.mp3",
    "bounce.mp3",
    "pray.mp3",
    "exchange.mp3",
    "buy.mp3",
    "start-game.mp3",
    "win-game.mp3",
    "draw-game.mp3",
    "die.mp3",
    "alert.mp3",
    "add-curse.mp3",
    "add-item.mp3",
    "turn-player.mp3",
]


def copy_file(src: Path, dst: Path) -> int:
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    return src.stat().st_size


def copy_webp_dir(src_dir: Path, dst_dir: Path) -> tuple[int, int]:
    count = 0
    total = 0
    if not src_dir.exists():
        return count, total
    for path in sorted(src_dir.rglob("*.webp")):
        rel = path.relative_to(src_dir)
        total += copy_file(path, dst_dir / rel)
        count += 1
    return count, total


def main() -> None:
    if not DOGFIELD.exists():
        raise SystemExit(f"Missing Dogfield public dir: {DOGFIELD}")

    total_bytes = 0
    counts: dict[str, int] = {}

    # 1. Catalog JSON
    en_json = DOGFIELD / "i18n" / "en.json"
    total_bytes += copy_file(en_json, PROTOCOL_RES / "catalog" / "en.json")
    total_bytes += copy_file(en_json, APP_ASSETS / "catalog" / "en.json")
    counts["catalog"] = 1

    # 2. Item WebP sprites (80x80)
    c, b = copy_webp_dir(DOGFIELD / "images" / "items", APP_ASSETS / "images" / "items")
    counts["item_sprites"] = c
    total_bytes += b

    # 3. Screen backdrops (home, menu, room, fog, tiebreak)
    c, b = copy_webp_dir(DOGFIELD / "images" / "screens", APP_ASSETS / "images" / "screens")
    counts["screens"] = c
    total_bytes += b

    # 4. Curse icons (small & medium)
    curses_total = 0
    for size in ("small", "medium"):
        c, b = copy_webp_dir(DOGFIELD / "images" / "curses" / size, APP_ASSETS / "images" / "curses" / size)
        curses_total += c
        total_bytes += b
    counts["curses"] = curses_total

    # 5. Guardian portraits (small & medium)
    guardians_total = 0
    for size in ("small", "medium"):
        c, b = copy_webp_dir(DOGFIELD / "images" / "guardians" / size, APP_ASSETS / "images" / "guardians" / size)
        guardians_total += c
        total_bytes += b
    counts["guardians"] = guardians_total

    # 6. Element & app icons (logo, icon)
    elem_src = DOGFIELD / "images" / "elements"
    elem_dst = APP_ASSETS / "images" / "elements"
    elem_count = 0
    for path in sorted(elem_src.glob("*.webp")):
        total_bytes += copy_file(path, elem_dst / path.name)
        elem_count += 1
    for name in ("logo.webp", "icon.webp"):
        src = DOGFIELD / "images" / name
        if src.exists():
            total_bytes += copy_file(src, APP_ASSETS / "images" / name)
            elem_count += 1
    counts["ui_icons"] = elem_count

    # 7. All original SFX (mp3)
    audio_src = DOGFIELD / "audio"
    audio_dst = APP_ASSETS / "audio"
    audio_count = 0
    if audio_src.exists():
        for src in sorted(audio_src.glob("*.mp3")):
            total_bytes += copy_file(src, audio_dst / src.name)
            audio_count += 1
    counts["audio_sfx"] = audio_count

    print("Imported assets:", counts)
    print(f"Total size: {total_bytes / 1024:.1f} KiB")


if __name__ == "__main__":
    main()
