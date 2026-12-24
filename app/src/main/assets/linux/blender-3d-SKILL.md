# Blender (3D) · CLI-Anything — `SKILL.md`

> Headless Blender 3D modeling, rendering & live **1:1 Preview Monitor** playbook for **Zero**.
> Installed assets root: `/opt/zero-skills/blender-3d/`
> Cloned repo root: `/opt/zero-skills/blender-3d/repos/CLI-Anything`
> Live preview folder: `/tmp/zero-blender-preview/`

## 1. Pre-Installed Repository (Do NOT Re-Download!)

Zero automatically downloads `HKUDS/CLI-Anything` into `/opt/zero-skills/blender-3d/repos/CLI-Anything` when the user taps **+** on **Blender (3D)**:

- **CLI-Anything:** `/opt/zero-skills/blender-3d/repos/CLI-Anything`
  - Repo: `https://github.com/HKUDS/CLI-Anything`
  - Look for the Blender harness inside `CLI-Anything` (`find /opt/zero-skills/blender-3d/repos/CLI-Anything -maxdepth 4 -iname "*blender*"`).
  - **Rule:** Pull skills, agent harnesses, scripts, and plugin helpers directly from this folder — **never re-clone** if it already exists.

## 2. Engine Setup (Terminal Check)

Before building a 3D scene:
1. Check if `blender` is installed: `command -v blender && blender --version`.
   - If missing, try installing in Alpine Linux: `apk add --no-cache blender` (if unavailable on the current APK repo, report clearly and offer Python `trimesh`/procedural `.obj`/`.glb` export + software raster preview fallback).
2. Inspect the `CLI-Anything` Blender harness (`cli-anything-blender` / Python helpers under `repos/CLI-Anything/blender` or matching path). If its Python package needs setup, install it cleanly inside a local venv (e.g. `/opt/zero-skills/blender-3d/.venv`).

## 3. Mandatory Live 1:1 Preview Monitor Protocol

Zero has a built-in **1:1 Live Preview Monitor** watching `/tmp/zero-blender-preview/` every 1.5 seconds.
As you build the 3D model stage by stage (blockout → geometry → materials → lighting → final hero), ALWAYS push updated **1:1 square (`768×768`)** quick-preview renders so the user can watch the build live:

```sh
mkdir -p /tmp/zero-blender-preview
```

At **every stage**:
1. Write a short status line to `/tmp/zero-blender-preview/status.txt`, e.g.:
   ```sh
   echo "Stage 2/5 · Modeling body & wings" > /tmp/zero-blender-preview/status.txt
   ```
2. Preserve the previous hero frame so the monitor's **PREV HERO** thumbnail updates:
   ```sh
   [ -f /tmp/zero-blender-preview/hero.png ] && cp /tmp/zero-blender-preview/hero.png /tmp/zero-blender-preview/prev_hero.png
   ```
3. Render the new **1:1** frame directly to a temp file and atomically rename to `/tmp/zero-blender-preview/hero.png` (so the app never reads a half-written PNG):
   ```sh
   mv /tmp/zero-blender-preview/hero_tmp.png /tmp/zero-blender-preview/hero.png
   ```
4. When possible, also save a flat/workbench or wireframe check frame to `/tmp/zero-blender-preview/workbench.png` (atomic rename via `workbench_tmp.png`).

## 4. Model Export & Live 3D GLB Delivery

1. Save the editable `.blend` scene AND export a portable `.glb` file to the active project/output folder.
2. **Always also copy/export the live interactive `.glb` to `/tmp/zero-blender-preview/model.glb`** (atomic rename via `model_tmp.glb`) so the user can drag, rotate, and zoom it directly inside Zero's **Preview Monitor → 3D GLB** tab:
   ```python
   bpy.ops.export_scene.gltf(filepath='/tmp/zero-blender-preview/model_tmp.glb', export_format='GLB')
   ```
   ```sh
   mv /tmp/zero-blender-preview/model_tmp.glb /tmp/zero-blender-preview/model.glb
   ```
3. Push the final polished **1:1** render to `/tmp/zero-blender-preview/hero.png` and set `status.txt` to `Done · Final HERO & 3D GLB ready ✓`.
3. Clearly report the saved file paths (`.blend`, `.glb`/`.obj`, final PNG) and key scene stats (objects, vertex/poly count, render resolution).
