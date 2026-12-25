# Motion Graphics Studio — `SKILL.md`

> Cinematic Motion Graphics, **3D Videos**, **PixelFX VFX/Powers**, **Clean Voice + Smooth Ambience + SFX** & Video Editing for **Zero**.
> Root: `/opt/zero-skills/motion-graphics/repos/` (never re-clone existing folders)

## 1-Line Repo Map (Pick Right Tool From User Prompt)
- **`hyperframes`** (`repos/hyperframes`) — HTML/CSS/GSAP→MP4 video engine with **`/hyperframes-registry` (~450 blocks: kinetic type, transitions, charts, maps, 3D & camera moves)** and `/media-use` audio/color mixing.
- **`motion-design-skill`** (`repos/motion-design-skill`) — Official LottieFiles easing curves, choreography, overshoot & Disney's 12 motion principles.
- **`lemo-opuscar`** (`repos/lemo-opuscar`) — **99 ready-to-use code film styles** (`styles/<style>/STYLE.md`) rendered via Canvas/WebGL with matching visual & sound direction.
- **`pixelfx`** (`repos/pixelfx`) — **244 code-driven VFX & animation assets (zero images!)**: moves (12), fire (12), explosions (12), water (12), ice (10), magic, weather, UI, pickups, critters & **61 character-acted power effects** (wind-up, hitstop freeze frames, dual `color` + additive `light` glow buffers).
- **`earshot`** (`repos/earshot`) — CPU-only procedural audio engine (**922 sounds / 252 film sound designs**) for plain-English **SFX AND continuous looping background ambience** (`earshot build`, 8 emotion axes, clean LUFS leveling).
- **`CLI-Anything · Audacity`** (`repos/CLI-Anything/audacity/agent-harness`) — Voiceover cleanup, noise reduction, gentle EQ/compression, ducking & multi-track mixing.
- **`CLI-Anything · Shotcut`** (`repos/CLI-Anything/shotcut/agent-harness`) — Multi-clip timeline editing, cuts, transitions, overlays, subtitles & final MP4 assembly.

## Auto-Routing Table
| Prompt asks for… | Use |
| :--- | :--- |
| Explainer, reel, kinetic typography, launch/product video | **`hyperframes`** + **`motion-design-skill`** + **`lemo-opuscar`** + **`earshot`** |
| **3D video / 3D scene showcase** | **Blender/Three.js/WebGL detailed models** + **`hyperframes` 3D/camera blocks** + **`earshot` smooth ambience & SFX** |
| **Powers, spells, fire, explosions, magic, impacts, pixel VFX** | **`pixelfx`** (pick exact IDs from catalog, render `color` + additive `light` + hitstop!) + **`earshot`** |
| Voiceover cleanup, podcast polish, noise removal, loudness | **`CLI-Anything · Audacity`** |
| Cutting/merging video clips, transitions, timeline edit | **`CLI-Anything · Shotcut`** |

---

## Mandatory Audio-Visual Quality Standard (3D Videos, Reels & Explainers)

Users hate flat visuals, robotic audio, and harsh/irritating music. ALWAYS hit **all 4 layers** cleanly:

### 1. Detailed Visuals & 3D Scenes
- Never output empty flat boxes or rushed placeholder shapes — add layered geometry, proper lighting (key + fill + rim), contact shadows, depth/camera movement, and crisp high-contrast typography.
- For **power / combat / magic / action scenes**, pull real effects from **`repos/pixelfx`** (dual-buffer `color` + additive `light` glow, `windup → hitstop freeze → recovery` timing) instead of faking weak circles.
- Check `repos/lemo-opuscar/styles/` for cohesive art direction and `repos/hyperframes` registry blocks before coding from scratch.

### 2. Clean, Natural Voiceover
- **Never** speed up, pitch-warp, or chop words.
- If the user provides `assets/voice.mp3`, keep its exact timing untouched (apply only gentle Audacity noise cleanup & high-pass/de-ess if noisy).
- If generating TTS narration, use clear natural pacing with brief breathing pauses (`0.3–0.6s`) between key beats so visuals land smoothly.

### 3. Smooth, Continuous, Low-Volume Background Sound (NON-IRRITATING!)
- **Always** place a **continuous, smooth, mood-matched background bed** underneath the whole video (never dead awkward silence, and never loud jarring loops!):
  - **Calm/tech/3D showcase:** soft warm pad, gentle ambient drone, subtle lo-fi pulse, or airy room tone.
  - **Documentary/story:** delicate atmospheric texture / soft wind / minimal strings pad.
  - **Action/energy:** smooth rhythmic bass pulse without piercing treble.
- Use **`earshot`** (ambience loops seamlessly by default!) or generate a warm soft pad locally via Python/FFmpeg (low-pass filter around `3–5 kHz` so it never hurts ears).
- **Mandatory Volume & Ducking Rule:**
  - Keep background bed **low and cozy**: **`-22 dB` to `-18 dB` under voice** (sidechain duck gently when speaking, lift slightly +3 dB only during silent visual breaks).
  - Add smooth **`1.5s` fade-in** at start and **`2.0s` fade-out** at end — zero abrupt clicks or pops.

### 4. Crisp, Synced SFX (Subtle, Never Harsh)
- Use **`earshot`** plain-English designs (e.g., soft `whoosh` on transitions, subtle `thump` when cards settle, `chime` on highlights, layered `earshot build` for power/impact beats).
- Place SFX cleanly on visual moments (target `-14` to `-16 LUFS` peak balance, zero clipping, brief `0.2s` breath before the big payoff line).

---

## Export Rule (Always Playable on Android)
- Final MP4 **must** use universal encoding:
  ```bash
  ffmpeg -y ... -c:v libx264 -pix_fmt yuv420p -movflags +faststart -c:a aac -b:a 192k -ar 48000 out/final_motion.mp4
  ```
- Before finishing: extract 3–4 key frames to verify no clipping/overlap/blank frames, verify audio isn't peaking (`ffmpeg -i out/final_motion.mp4 -af volumedetect -f null -`), and report the exact saved output path(s).
