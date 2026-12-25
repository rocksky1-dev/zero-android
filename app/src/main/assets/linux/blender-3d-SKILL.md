# Blender (3D) · CLI-Anything — `SKILL.md`

> Detailed Headless Blender 3D Modeling, Animation, 3D Video & Live **1:1 Preview Monitor** for **Zero**.
> Root: `/opt/zero-skills/blender-3d/repos/CLI-Anything` (never re-clone if present)
> Live preview folder: `/tmp/zero-blender-preview/`

## 1-Line Repo Map
- **`CLI-Anything · Blender`** (`repos/CLI-Anything/blender/agent-harness`) — Headless Blender scripting/CLI harness for detailed 3D modeling, PBR materials, rigging, camera animation, renders & `.glb` export.

## Engine Setup
1. Verify `command -v blender && blender --version` (try `apk add --no-cache blender` if missing; if unavailable, report clearly and use procedural Python `trimesh`/`.glb` fallback).
2. Inspect `repos/CLI-Anything/blender` for helper scripts before writing custom wrappers.

## 3D Model & Scene Quality Bar (No Flat/Lazy Shapes!)
- Build **detailed multi-part geometry** (bevels, clean proportions, subdivisions where needed, zero floating/disconnected parts).
- Always set **PBR materials** (roughness/metallic variation, subtle color/procedural bump — never flat default gray).
- Use **3-point studio lighting** (warm key + cool fill + crisp rim light) + soft ground/shadow catcher for depth.
- For **3D videos/turntables**: animate smooth camera easing (no jerky cuts), render with `libx264 -pix_fmt yuv420p -movflags +faststart`, and if audio is requested add a **smooth, low-volume continuous ambient bed (`-22` to `-18 dB` under voice, 1.5–2s fade-in/out)** + subtle SFX so it sounds cinematic and never irritates ears.

## Mandatory Live 1:1 Preview Monitor Protocol
Zero watches `/tmp/zero-blender-preview/` every 1.5 seconds. At **every stage** (blockout → geometry → materials → lighting → final):
1. Update status: `echo "Stage 2/5 · Modeling details" > /tmp/zero-blender-preview/status.txt`
2. Preserve previous frame: `[ -f /tmp/zero-blender-preview/hero.png ] && cp /tmp/zero-blender-preview/hero.png /tmp/zero-blender-preview/prev_hero.png`
3. Atomically write new **1:1 (`768×768`)** render via temp rename: `mv /tmp/zero-blender-preview/hero_tmp.png /tmp/zero-blender-preview/hero.png` (and optional `workbench_tmp.png` → `workbench.png`).
4. **Always export live interactive `.glb`** to `/tmp/zero-blender-preview/model.glb` (via `model_tmp.glb`) so the user can orbit/zoom directly in Zero's **Preview Monitor → 3D GLB** tab!
5. Mark done: `echo "Done · Final HERO & 3D GLB ready ✓" > /tmp/zero-blender-preview/status.txt` and report exact saved `.blend`, `.glb`/`.obj`, and PNG/MP4 paths.
