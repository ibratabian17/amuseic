#!/usr/bin/env python3
"""Sync desktop JSON locales and SVG icons into Android generated resources."""

from __future__ import annotations

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Iterable
from xml.sax.saxutils import escape, quoteattr

ROOT_DIR = Path(__file__).resolve().parent.parent
LOCALES_DIR = ROOT_DIR / "assets" / "locales"
ICONS_DIR = ROOT_DIR / "assets" / "icons"
FONTS_DIR = ROOT_DIR / "assets" / "fonts"
DEFAULT_OUT_DIR = ROOT_DIR / "android" / "app" / "build" / "generated" / "amuseicRes"


def fmt_num(val: float) -> str:
    if abs(val) < 1e-9:
        return "0"
    rounded = round(val, 4)
    text = f"{rounded:.4f}".rstrip("0").rstrip(".")
    return "0" if text in ("", "-0") else text


def normalize_id(raw: str) -> str:
    norm = re.sub(r"[^a-z0-9]+", "_", raw.lower()).strip("_")
    if norm and norm[0].isdigit():
        norm = f"s_{norm}"
    return norm


def locale_dirs_for(stem: str) -> list[str]:
    if stem == "en-GB":
        return ["values", "values-en-rGB"]
    parts = stem.split("-")
    if len(parts) == 2:
        return [f"values-{parts[0].lower()}-r{parts[1].upper()}"]
    if len(parts) == 3:
        return [f"values-b+{parts[0].lower()}+{parts[1].title()}+{parts[2].upper()}"]
    return [f"values-{stem.lower()}"]


def escape_android_string(value: str) -> str:
    out = value.replace("\r", "")
    out = out.replace("\\", "\\\\")
    out = out.replace('"', '\\"')
    out = out.replace("'", "\\'")
    out = out.replace("\n", "\\n")
    out = out.replace("\t", "\\t")
    if out.startswith(("@", "?")):
        out = "\\" + out
    return escape(out)


def write_if_changed(path: Path, content: str) -> bool:
    data = content.encode("utf-8")
    if path.exists() and path.read_bytes() == data:
        return False
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return True


def sync_locales(out_dir: Path) -> tuple[int, set[Path]]:
    written: set[Path] = set()
    files = sorted(LOCALES_DIR.glob("*.json"))
    for locale_path in files:
        raw = json.loads(locale_path.read_text(encoding="utf-8"))
        seen: dict[str, str] = {}
        lines = [
            '<?xml version="1.0" encoding="utf-8"?>',
            '<resources xmlns:tools="http://schemas.android.com/tools" '
            'tools:ignore="MissingTranslation,TypographyDashes,TypographyEllipsis,TypographyQuotes,ExtraTranslation">',
        ]
        for key, entry in sorted(raw.items()):
            norm = normalize_id(key)
            if not norm:
                raise ValueError(f"{locale_path.name}: key {key!r} normalized to empty name")
            if norm in seen:
                raise ValueError(
                    f"{locale_path.name}: duplicate Android key {norm!r} from {seen[norm]!r} and {key!r}"
                )
            seen[norm] = key
            val = entry.get("value", "") if isinstance(entry, dict) else str(entry)
            if not isinstance(val, str):
                val = str(val)
            escaped = escape_android_string(val)
            lines.append(f'    <string name="{norm}" formatted="false">{escaped}</string>')
        lines.append("</resources>")
        xml_text = "\n".join(lines) + "\n"

        for qual_dir in locale_dirs_for(locale_path.stem):
            dest = out_dir / qual_dir / "strings_desktop.xml"
            write_if_changed(dest, xml_text)
            written.add(dest)
    return len(files), written


def normalize_hex_color(raw: str | None) -> str | None:
    if raw is None:
        return None
    val = raw.strip()
    if not val or val.lower() == "none" or val.lower() == "transparent":
        return None
    if val.lower() == "currentcolor":
        return "#FFFFFF"
    if val.startswith("#"):
        hex_part = val[1:]
        if len(hex_part) == 3:
            r, g, b = hex_part
            return f"#{r}{r}{g}{g}{b}{b}".upper()
        if len(hex_part) == 6 or len(hex_part) == 8:
            return f"#{hex_part.upper()}"
    if val.lower() == "white":
        return "#FFFFFF"
    if val.lower() == "black":
        return "#000000"
    return None


def parse_float(raw: str | None, default: float = 0.0) -> float:
    if raw is None:
        return default
    cleaned = re.sub(r"[a-zA-Z%]+$", "", raw.strip())
    if not cleaned:
        return default
    return float(cleaned)


def local_tag(el: ET.Element) -> str:
    return el.tag.split("}")[-1]


def rect_to_path(el: ET.Element) -> str:
    x = parse_float(el.attrib.get("x"), 0.0)
    y = parse_float(el.attrib.get("y"), 0.0)
    w = parse_float(el.attrib.get("width"), 0.0)
    h = parse_float(el.attrib.get("height"), 0.0)
    rx_raw = el.attrib.get("rx")
    ry_raw = el.attrib.get("ry")
    if rx_raw is None and ry_raw is None:
        rx = ry = 0.0
    elif rx_raw is None:
        ry = parse_float(ry_raw, 0.0)
        rx = ry
    elif ry_raw is None:
        rx = parse_float(rx_raw, 0.0)
        ry = rx
    else:
        rx = parse_float(rx_raw, 0.0)
        ry = parse_float(ry_raw, 0.0)
    rx = max(0.0, min(rx, w / 2.0))
    ry = max(0.0, min(ry, h / 2.0))
    if rx == 0.0 or ry == 0.0:
        return f"M{fmt_num(x)},{fmt_num(y)} h{fmt_num(w)} v{fmt_num(h)} h{fmt_num(-w)} Z"
    return (
        f"M{fmt_num(x + rx)},{fmt_num(y)} "
        f"H{fmt_num(x + w - rx)} "
        f"A{fmt_num(rx)},{fmt_num(ry)} 0 0 1 {fmt_num(x + w)},{fmt_num(y + ry)} "
        f"V{fmt_num(y + h - ry)} "
        f"A{fmt_num(rx)},{fmt_num(ry)} 0 0 1 {fmt_num(x + w - rx)},{fmt_num(y + h)} "
        f"H{fmt_num(x + rx)} "
        f"A{fmt_num(rx)},{fmt_num(ry)} 0 0 1 {fmt_num(x)},{fmt_num(y + h - ry)} "
        f"V{fmt_num(y + ry)} "
        f"A{fmt_num(rx)},{fmt_num(ry)} 0 0 1 {fmt_num(x + rx)},{fmt_num(y)} Z"
    )


def circle_to_path(el: ET.Element) -> str:
    cx = parse_float(el.attrib.get("cx"), 0.0)
    cy = parse_float(el.attrib.get("cy"), 0.0)
    r = parse_float(el.attrib.get("r"), 0.0)
    return (
        f"M{fmt_num(cx - r)},{fmt_num(cy)} "
        f"a{fmt_num(r)},{fmt_num(r)} 0 1,0 {fmt_num(2.0 * r)},0 "
        f"a{fmt_num(r)},{fmt_num(r)} 0 1,0 {fmt_num(-2.0 * r)},0 Z"
    )


def emit_path_xml(
    path_data: str,
    fill_color: str | None,
    fill_alpha: float,
    fill_rule: str | None,
    stroke_color: str | None,
    stroke_width: float | None,
    stroke_alpha: float,
    indent: str,
) -> str | None:
    d = path_data.strip()
    if not d:
        return None
    if fill_color is None and stroke_color is None:
        return None
    attrs = [f"android:pathData={quoteattr(d)}"]
    if fill_color is not None:
        attrs.append(f'android:fillColor="{fill_color}"')
        if fill_alpha < 0.9999:
            attrs.append(f'android:fillAlpha="{fmt_num(fill_alpha)}"')
        if fill_rule == "evenodd":
            attrs.append('android:fillType="evenOdd"')
    if stroke_color is not None:
        attrs.append(f'android:strokeColor="{stroke_color}"')
        if stroke_width is not None:
            attrs.append(f'android:strokeWidth="{fmt_num(stroke_width)}"')
        if stroke_alpha < 0.9999:
            attrs.append(f'android:strokeAlpha="{fmt_num(stroke_alpha)}"')
    joined = f"\n{indent}    ".join(attrs)
    return f"{indent}<path\n{indent}    {joined} />"


def collect_clip_paths(root: ET.Element) -> dict[str, str]:
    clips: dict[str, str] = {}
    for el in root.iter():
        if local_tag(el) == "clipPath":
            cid = el.attrib.get("id")
            if not cid:
                continue
            parts: list[str] = []
            for child in el:
                t = local_tag(child)
                if t == "path" and child.attrib.get("d"):
                    parts.append(child.attrib["d"].strip())
                elif t == "rect":
                    parts.append(rect_to_path(child))
                elif t == "circle":
                    parts.append(circle_to_path(child))
            if parts:
                clips[cid] = " ".join(parts)
    return clips


def render_children(
    children: Iterable[ET.Element],
    clip_paths: dict[str, str],
    inh_fill: str | None,
    inh_fill_opacity: float,
    inh_opacity: float,
    indent: str,
) -> list[str]:
    out: list[str] = []
    for child in children:
        tag = local_tag(child)
        if tag in ("defs", "clipPath", "title", "desc"):
            continue

        cur_opacity = inh_opacity * parse_float(child.attrib.get("opacity"), 1.0)
        cur_fill_opacity = inh_fill_opacity * parse_float(child.attrib.get("fill-opacity"), 1.0)
        if "fill" in child.attrib:
            cur_fill = normalize_hex_color(child.attrib.get("fill"))
        else:
            cur_fill = inh_fill

        if tag == "g":
            clip_attr = child.attrib.get("clip-path", "")
            m = re.match(r"url\(#([^)]+)\)", clip_attr.strip())
            clip_d = clip_paths.get(m.group(1)) if m else None
            if clip_d:
                inner = render_children(
                    child, clip_paths, cur_fill, cur_fill_opacity, cur_opacity, indent + "    "
                )
                if inner:
                    out.append(f"{indent}<group>")
                    out.append(f"{indent}    <clip-path android:pathData={quoteattr(clip_d)} />")
                    out.extend(inner)
                    out.append(f"{indent}</group>")
            else:
                out.extend(
                    render_children(child, clip_paths, cur_fill, cur_fill_opacity, cur_opacity, indent)
                )
            continue

        path_data: str | None = None
        if tag == "path":
            path_data = child.attrib.get("d")
        elif tag == "rect":
            path_data = rect_to_path(child)
        elif tag == "circle":
            path_data = circle_to_path(child)
        else:
            continue

        if not path_data:
            continue

        stroke_color = normalize_hex_color(child.attrib.get("stroke"))
        stroke_width = (
            parse_float(child.attrib.get("stroke-width"), 1.0)
            if "stroke-width" in child.attrib
            else None
        )
        stroke_opacity = cur_opacity * parse_float(child.attrib.get("stroke-opacity"), 1.0)
        fill_rule = child.attrib.get("fill-rule")

        node = emit_path_xml(
            path_data=path_data,
            fill_color=cur_fill,
            fill_alpha=cur_opacity * cur_fill_opacity,
            fill_rule=fill_rule,
            stroke_color=stroke_color,
            stroke_width=stroke_width,
            stroke_alpha=stroke_opacity,
            indent=indent,
        )
        if node:
            out.append(node)
    return out


def convert_svg_to_vector(svg_path: Path) -> str:
    root = ET.parse(svg_path).getroot()
    vb = root.attrib.get("viewBox", "")
    if vb.strip():
        parts = [float(x) for x in re.split(r"[\s,]+", vb.strip()) if x]
        if len(parts) != 4:
            raise ValueError(f"{svg_path}: invalid viewBox {vb!r}")
        min_x, min_y, vb_w, vb_h = parts
    else:
        min_x = min_y = 0.0
        vb_w = parse_float(root.attrib.get("width"), 24.0)
        vb_h = parse_float(root.attrib.get("height"), 24.0)

    if vb_w <= 0 or vb_h <= 0:
        raise ValueError(f"{svg_path}: non-positive dimensions {vb_w}x{vb_h}")

    scale = 24.0 / max(vb_w, vb_h)
    dp_w = fmt_num(vb_w * scale)
    dp_h = fmt_num(vb_h * scale)

    if "fill" in root.attrib:
        root_fill = normalize_hex_color(root.attrib.get("fill"))
    else:
        root_fill = "#FFFFFF"
    root_opacity = parse_float(root.attrib.get("opacity"), 1.0)
    root_fill_opacity = parse_float(root.attrib.get("fill-opacity"), 1.0)

    clip_paths = collect_clip_paths(root)
    needs_translate = abs(min_x) > 1e-6 or abs(min_y) > 1e-6
    child_indent = "        " if needs_translate else "    "
    body = render_children(
        root, clip_paths, root_fill, root_fill_opacity, root_opacity, child_indent
    )

    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        f'    android:width="{dp_w}dp"',
        f'    android:height="{dp_h}dp"',
        f'    android:viewportWidth="{fmt_num(vb_w)}"',
        f'    android:viewportHeight="{fmt_num(vb_h)}">',
    ]
    if needs_translate:
        lines.append(
            f'    <group android:translateX="{fmt_num(-min_x)}" android:translateY="{fmt_num(-min_y)}">'
        )
        lines.extend(body)
        lines.append("    </group>")
    else:
        lines.extend(body)
    lines.append("</vector>")
    return "\n".join(lines) + "\n"


def sync_svgs(out_dir: Path) -> tuple[int, set[Path]]:
    written: set[Path] = set()
    svg_files = sorted(ICONS_DIR.rglob("*.svg"))
    seen_names: dict[str, Path] = {}
    drawable_dir = out_dir / "drawable"
    for svg_path in svg_files:
        rel = svg_path.relative_to(ICONS_DIR).with_suffix("")
        res_name = "ic_" + normalize_id("_".join(rel.parts))
        if res_name in seen_names:
            raise ValueError(
                f"Duplicate drawable name {res_name!r} for {seen_names[res_name]} and {svg_path}"
            )
        seen_names[res_name] = svg_path
        dest = drawable_dir / f"{res_name}.xml"
        xml_text = convert_svg_to_vector(svg_path)
        write_if_changed(dest, xml_text)
        written.add(dest)
    return len(svg_files), written


def sync_fonts(out_dir: Path) -> tuple[int, set[Path]]:
    written: set[Path] = set()
    if not FONTS_DIR.is_dir():
        return 0, written
    font_dir = out_dir / "font"
    ttf_files = sorted(FONTS_DIR.glob("*.ttf"))
    for font_path in ttf_files:
        res_name = normalize_id(font_path.stem)
        dest = font_dir / f"{res_name}.ttf"
        data = font_path.read_bytes()
        if not dest.exists() or dest.read_bytes() != data:
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)
        written.add(dest)
    return len(ttf_files), written


def prune_stale(out_dir: Path, keep_files: set[Path]) -> None:
    if not out_dir.exists():
        return
    for sub in ("drawable", "font"):
        sub_dir = out_dir / sub
        if sub_dir.exists():
            for entry in list(sub_dir.iterdir()):
                if entry.is_file() and entry not in keep_files:
                    entry.unlink()
    for entry in list(out_dir.iterdir()):
        if entry.is_dir() and entry.name.startswith("values"):
            candidate = entry / "strings_desktop.xml"
            if candidate.exists() and candidate not in keep_files:
                candidate.unlink()
            if not any(entry.iterdir()):
                entry.rmdir()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--out",
        type=Path,
        default=DEFAULT_OUT_DIR,
        help="Output Android generated resources directory",
    )
    args = parser.parse_args()
    out_dir = args.out.resolve()

    if not LOCALES_DIR.is_dir():
        print(f"error: locales dir not found: {LOCALES_DIR}", file=sys.stderr)
        return 1
    if not ICONS_DIR.is_dir():
        print(f"error: icons dir not found: {ICONS_DIR}", file=sys.stderr)
        return 1

    locale_count, locale_files = sync_locales(out_dir)
    svg_count, svg_files = sync_svgs(out_dir)
    font_count, font_files = sync_fonts(out_dir)
    prune_stale(out_dir, locale_files | svg_files | font_files)
    print(
        f"[ok] Synced {locale_count} locale files, {svg_count} SVG drawables, and {font_count} fonts -> {out_dir}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
