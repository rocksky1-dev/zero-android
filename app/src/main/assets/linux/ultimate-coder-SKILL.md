# Ultimate Coder — `SKILL.md`

> Full-stack Engineering, Android, UI/UX & GameDev playbook for **Zero**.
> Installed assets root: `/opt/zero-skills/ultimate-coder/`
> Cloned open-source repos root: `/opt/zero-skills/ultimate-coder/repos/`

## Pre-Installed Repositories (Do NOT Re-Download If Already Present!)

Zero automatically downloads these 3 repositories into `/opt/zero-skills/ultimate-coder/repos/` when the user taps **+** on **Ultimate Coder**:

1. **Android Official Skills:** `/opt/zero-skills/ultimate-coder/repos/android-skills`
   - Repo: `https://github.com/android/skills`
   - Use for: Android Studio / Gradle projects, Jetpack Compose, Kotlin/Java architecture, Material 3 UI, lifecycle, permissions, performance, and Play-ready builds.
2. **UI/UX Pro Max Skill:** `/opt/zero-skills/ultimate-coder/repos/ui-ux-pro-max-skill`
   - Repo: `https://github.com/nextlevelbuilder/ui-ux-pro-max-skill`
   - Use for: Websites, SaaS dashboards, landing pages, mobile/web design systems, typography pairings, color palettes, spacing rhythm, responsive layouts, micro-interactions, and accessibility polish.
3. **Awesome GameDev Agent Skills:** `/opt/zero-skills/ultimate-coder/repos/awesome-gamedev-agent-skills`
   - Repo: `https://github.com/gamedev-skills/awesome-gamedev-agent-skills`
   - Use for: 2D/3D games (HTML5 Canvas, WebGL/Three.js, Godot, Unity, Phaser, PyGame, etc.), game loops, physics, collisions, level design, shader/audio polish, HUD, and performance tuning.

**Rule:** First inspect `ls -la /opt/zero-skills/ultimate-coder/repos/` and search inside the relevant repo folder(s) for matching skills, checklists, templates, scripts, or assets (`find /opt/zero-skills/ultimate-coder/repos/<folder> -maxdepth 3 -name "*SKILL*" -o -name "*.md"`). Pull and apply them directly — **never re-clone repos that already exist**. If a single repo folder is missing, clone only that missing repo (`git clone --depth 1 --single-branch <url> /opt/zero-skills/ultimate-coder/repos/<name>`).

## Workflow by Project Type

### 1. Android App
1. Read matching skill files from `/opt/zero-skills/ultimate-coder/repos/android-skills` for the requested component (Compose UI, Navigation, ViewModel/State, Gradle, WorkManager, Camera, etc.).
2. Combine with **UI/UX Pro Max** color, contrast, typography, and spacing rules for crisp Material 3 screens.
3. **Custom App Logo / Launcher Icon (MANDATORY):** Whenever creating a new Android app (unless the user already provides a logo), **design and generate a clean, original app logo yourself** matching the app's name, theme, and color palette — **never** leave the default Android Studio template/green robot icon!
   - Create adaptive icon XMLs (`res/mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`) with crisp custom foreground (`res/drawable/ic_launcher_foreground.xml` — kept safely inside the 66dp/108dp safe zone) and matching background (`res/drawable/ic_launcher_background.xml` with solid or subtle gradient).
   - Also generate fallback PNG launcher icons (`ic_launcher.png` & `ic_launcher_round.png`) across `mipmap-mdpi` (48×48), `hdpi` (72×72), `xhdpi` (96×96), `xxhdpi` (144×144), and `xxxhdpi` (192×192) when Python/Pillow or image tools are available.
   - Wire both `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"` properly in `AndroidManifest.xml`, and validate the XML before finishing.
4. Keep code clean, crash-safe (no silent swallowed errors, proper lifecycle/thread handling, checked permissions), and verify build/syntax before finishing.

### 2. Website / Web App / Dashboard
1. Pull design system, layout patterns, palette, font pairing, and component checklists from `/opt/zero-skills/ultimate-coder/repos/ui-ux-pro-max-skill`.
2. Build responsive, mobile-first UI with clear visual hierarchy, smooth hover/focus states, zero cluttered walls of text, and clean semantic HTML/CSS/JS (or React/Next/Vite as requested).
3. Fetch or wire any needed local assets/templates through the terminal, and verify syntax/build with no broken paths or console errors.

### 3. Game / Interactive Experience
1. Read relevant engine/genre skills from `/opt/zero-skills/ultimate-coder/repos/awesome-gamedev-agent-skills`.
2. Pair with **UI/UX Pro Max** for crisp HUD, menus, buttons, and visual feedback (screen shake, hitstop, particles, sound cues).
3. Guarantee a solid game loop (`dt` clamping, responsive controls for touch + keyboard, clean restart state, zero NaN/physics explosions) and test/verify code cleanly.

## Quality Bar
- Pick only the repo skills that actually match the user's request; read the real file before coding instead of guessing.
- Never dump half-finished stubs, fake placeholder URLs, or untested imports.
- When building inside Zero Linux terminal, download/install any required project dependencies cleanly and verify the output compiles/runs before handing it back.
