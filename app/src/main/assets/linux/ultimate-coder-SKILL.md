# Ultimate Coder — `SKILL.md`

> Full-Stack Engineering, Android Apps, Web UI/UX & GameDev (incl. **Godot**) for **Zero**.
> Root: `/opt/zero-skills/ultimate-coder/repos/` (never re-clone existing folders)

## 1-Line Repo Map (Pick Right Tool From User Prompt)
- **`android-skills`** (`repos/android-skills`) — Official Android skills for Kotlin/Java, Jetpack Compose, Material 3, Gradle, lifecycle, permissions & Play-ready APKs.
- **`ui-ux-pro-max-skill`** (`repos/ui-ux-pro-max-skill`) — Design System Generator (`styles.csv`, 34 landing patterns, palettes, font pairings, anti-patterns & pre-delivery UI checklist — zero emoji icons!).
- **`awesome-gamedev-agent-skills`** (`repos/awesome-gamedev-agent-skills`) — **82 game dev skills across 12 engines** (Godot, Unity, Unreal, Bevy, Phaser, Three.js, Roblox) with smart **router** & **Game Loop** playtest-refinement workflow.
- **`CLI-Anything · Godot`** (`repos/CLI-Anything/godot/agent-harness`) — Terminal harness to create, inspect & edit Godot `project.godot`, scenes (`.tscn`), GDScript (`.gd`) & run headless checks.

## Auto-Routing Table
| Prompt asks for… | Use |
| :--- | :--- |
| Android app / APK / Kotlin / Java / Compose | **`android-skills`** + **`ui-ux-pro-max-skill`** + mandatory custom logo |
| Website, landing page, SaaS dashboard, web app | **`ui-ux-pro-max-skill`** |
| **Godot 2D/3D game** (`.tscn`, `.gd`, `project.godot`) | **`CLI-Anything · Godot`** + **`awesome-gamedev-agent-skills`** + **`ui-ux-pro-max-skill`** |
| Browser/Canvas/WebGL/Unity/Phaser/PyGame game | **`awesome-gamedev-agent-skills`** + **`ui-ux-pro-max-skill`** |

## Key Rules
1. **Check first:** `ls /opt/zero-skills/ultimate-coder/repos/` — never re-clone existing repos. Read the matching skill file before coding.
2. **Android Custom Logo (MANDATORY):** Never leave the default green robot/template icon! Generate a clean custom logo matching the app's name & palette:
   - Adaptive XMLs (`res/mipmap-anydpi-v26/ic_launcher.xml` & `ic_launcher_round.xml`) with safe-zone foreground + background drawables.
   - Fallback PNGs across `mipmap-mdpi` (48) through `xxxhdpi` (192) when image tools exist.
   - Wire `android:icon` and `android:roundIcon` in `AndroidManifest.xml` and validate XML.
3. **Web & UI Craft:** Mobile-first responsive layouts, proper contrast, crisp typography, smooth states, no broken paths, zero emojis as UI icons.
4. **Game Quality:** Use `awesome-gamedev-agent-skills`'s router + Game Loop; clamp `dt`, support touch + keyboard controls, clean restart state, juice (screen shake/hitstop/particles/SFX), and headless check (`godot --headless --quit` for Godot when installed).
5. **Verify before finishing:** Syntax/XML/build check cleanly and report exact output paths.
