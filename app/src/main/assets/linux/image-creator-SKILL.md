# Image Creator — `SKILL.md`

> Logos, Vector Art, Raster Photo Edits & Structured Diagrams for **Zero**.
> Root: `/opt/zero-skills/image-creator/repos/` (never re-clone existing folders)

## 1-Line Repo Map (Pick Right Tool From User Prompt)
- **`logo-design-skill`** (`repos/logo-design-skill`) — Professional SVG brand logos & app icons with **1,400+ logo references**, SVG audit, **16px pixel/one-color/reversed/squint test sheets**, mockups, and favicon/app-icon export.
- **`CLI-Anything · GIMP`** (`repos/CLI-Anything/gimp/agent-harness`) — Photo editing, retouching, color grading, thumbnails, composite posters, background removal & pixel filters (`.png`/`.jpg`/`.webp`/`.xcf`).
- **`CLI-Anything · Inkscape`** (`repos/CLI-Anything/inkscape/agent-harness`) — Crisp vector illustrations, stickers, badges, geometric posters & high-DPI SVG→PNG export.
- **`CLI-Anything · Mermaid`** (`repos/CLI-Anything/mermaid/agent-harness`) — Flowcharts, architecture, sequence, ER & state diagrams (`.mmd`/`.svg`/`.png`).

## Auto-Routing Table
| Prompt asks for… | Use | Output |
| :--- | :--- | :--- |
| Brand logo, emblem, monogram, app icon, favicon kit | **`logo-design-skill`** (+ Inkscape for PNG render) | `.svg` + `1024×1024` `.png` + concept sheet |
| Thumbnail, photo edit, retouch, poster composite, BG remove | **`CLI-Anything · GIMP`** | `.png` / `.jpg` / `.webp` |
| Vector art, sticker, badge, sharp typographic banner | **`CLI-Anything · Inkscape`** | `.svg` + high-DPI `.png` |
| Flowchart, ERD, sequence, system chart | **`CLI-Anything · Mermaid`** | `.mmd` + `.svg` + `.png` |
| Styled banner combining vector logo + photo/effects | **`logo-design-skill` / Inkscape → GIMP** | Final crisp `.png` |

## Fast Execution Rules
1. **Check first:** `ls /opt/zero-skills/image-creator/repos/` — never re-clone existing repos.
2. **Logo Design Checkpoint:** When using `logo-design-skill`, generate distinct SVG concepts, run its dependency-free Python audit & test sheet (`16px` readability, monochrome, reversed contrast), show one overview sheet with your pick, and export the full PNG/icon kit once approved (or directly if the user explicitly asks for a single instant logo).
3. **Raster & Vector Quality:** Always inspect exported dimensions & non-empty size (`ls -lh`), keep high contrast and clean margins (zero clipped text), and save both editable source (`.svg`/`.xcf`/`.mmd`) and viewable `.png`.
4. **Report exact saved paths** for every generated file.
