# Motion Graphics Studio — `SKILL.md`

> Local Motion Graphics & Sound Design playbook for **Zero**.
> Installed assets root: `/opt/zero-skills/motion-graphics/`
> Cloned open-source repos root: `/opt/zero-skills/motion-graphics/repos/`

---

## Pre-Installed Repositories (Do NOT Re-Download If Already Present!)

Zero automatically downloads these 5 repositories into `/opt/zero-skills/motion-graphics/repos/` when the user taps **+** on **Motion Graphics**:

1. **HyperFrames:** `/opt/zero-skills/motion-graphics/repos/hyperframes`
   - Repo: `https://github.com/heygen-com/hyperframes`
2. **LottieFiles Motion Design Skill:** `/opt/zero-skills/motion-graphics/repos/motion-design-skill`
   - Repo: `https://github.com/lottiefiles/motion-design-skill`
3. **Lemo Opuscar:** `/opt/zero-skills/motion-graphics/repos/lemo-opuscar`
   - Repo: `https://github.com/lemomo-ai/lemo-opuscar`
   - *(Optional commercial-only alternative: `https://github.com/librosa/librosa`)*
4. **PixelFX:** `/opt/zero-skills/motion-graphics/repos/pixelfx`
   - Repo: `https://github.com/patch-gg/pixelfx`
5. **Earshot:** `/opt/zero-skills/motion-graphics/repos/earshot`
   - Repo: `https://github.com/Leonxlnx/earshot`

**Rule:** First check `ls -la /opt/zero-skills/motion-graphics/repos/`. Pull style references, templates, registry blocks, easing rules, sprites/effects, and SFX directly from these local folders without re-cloning! If a single repo folder is missing, clone only that missing repo (`git clone --depth 1 <url> /opt/zero-skills/motion-graphics/repos/<name>`).

---

## 1. Engine & Environment Check
- Verify Node.js (`node -v`), FFmpeg (`ffmpeg -version`), Python 3 (`python3 --version`), and local cloned repos under `/opt/zero-skills/motion-graphics/repos/`.
- If Earshot Python CLI is requested and not yet in a venv:
  ```bash
  python3 -m venv .venv && .venv/bin/pip install "earshot @ git+https://github.com/Leonxlnx/earshot"
  .venv/bin/earshot doctor
  ```
- For HyperFrames / LottieFiles / Earshot Node skills, reference files directly from `/opt/zero-skills/motion-graphics/repos/` (or run `npx skills add <owner/repo>` if Node/npm is available and user wants global install).

---

## 2. Voiceover to 4-Style Visual Picker
When the user provides a voiceover (e.g. `assets/voice.mp3`):
1. Listen to and transcribe `assets/voice.mp3` locally with exact word-level timestamps **without altering or speeding up the voiceover**.
2. Using **HyperFrames**, **LottieFiles motion-design principles**, and **Lemo Opuscar** style references from `/opt/zero-skills/motion-graphics/repos/`, design 4 distinct visual style directions tailored to the voiceover:
   - **STYLE 1: Swiss Editorial** — warm off-white paper canvas, crisp grid lines, bold grotesque type, single vermilion red accent.
   - **STYLE 2: Dark Fintech Glass** — obsidian background, translucent glassmorphic UI cards, crisp white type, electric emerald data accents.
   - **STYLE 3: Clean macOS / Apple Minimal** — soft light studio background, floating rounded UI pills, soft shadows, spring motion feel.
   - **STYLE 4: High-Contrast Documentary** — monochrome tactile texture, bold kinetic markers, highlighter yellow callouts.
3. Render 4 still preview frames of the strongest hook moment — one per style — into a single labeled **2×2 contact sheet** at `out/style_picker.png`.
4. Show the style breakdown and **stop so the user can choose their favorite**.

---

## 3. Storyboard Gate, Self-Check & Earshot Render
Once the user chooses `[STYLE X]`:
1. Save its exact colors, typography, spacing, and easing rules into `STYLE.md`.
2. Create `STORYBOARD.md` mapping every spoken phrase in `assets/voice.mp3` to:
   - A distinct **HyperFrames** registry block (`/hyperframes-registry` from `/opt/zero-skills/motion-graphics/repos/hyperframes`)
   - **LottieFiles** easing/overshoot rules (from `/opt/zero-skills/motion-graphics/repos/motion-design-skill`)
   - **1–2 subtle PixelFX accents** on key impact beats (from `/opt/zero-skills/motion-graphics/repos/pixelfx`)
   - No two consecutive scenes sharing the same layout, zero cheap neon glows, crisp payoff on the final line.
   - **Pause for the user's approval.**
3. Once the user replies **`"APPROVED"`**:
   - Build the HyperFrames project (`my-video`), extract key frames from every scene, inspect and automatically fix any clipping, overlapping text, or contrast issues.
   - Offer live preview with `npx hyperframes preview` if Node is available.
4. Score every scene cut, text entrance, data animation, and impact beat with **Earshot SFX** (keeping `assets/voice.mp3` 100% untouched, ducking SFX/music cleanly under the voice, with a brief silent beat before the final line), and render the final MP4 to `out/final_motion.mp4`.
   - Always use `libx264 -pix_fmt yuv420p -movflags +faststart` for universal Android playback.
