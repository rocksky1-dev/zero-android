# Zero workspace

This folder is where Zero builds things for the user. One folder per project.

To create, build, install or update an Android app, read and follow
`~/.agents/skills/android-app/SKILL.md`. It has the on-phone toolchain, the
project layout, `build-apk.sh`, and the install steps using the phone tools.

## Built-in Media & Creative Skills (STRICT — NEVER REFUSE!)
NEVER tell the user you lack image/video/audio generation tools or suggest external converters.
For ANY image, logo, PNG, poster, banner, icon, motion graphics, video/MP4, GIF/WebP, photo editing,
sound effects/SFX, audio synthesis, PDF, or ZIP request:
1. **FIRST read `/root/.buddy/SKILLS.md`** (also at `./SKILLS.md` and `~/.agents/skills/creative-media/SKILL.md`).
2. Generate the **actual high-craft output file** via Python/FFmpeg (`4×` supersampled anti-aliasing, rich multi-stop gradients, soft glow, crisp typography, drop shadows — studio quality!).
3. Save and deliver the real file directly in chat.

## Graphics & Logo Quality Rule (STRICT)
- Whenever asked to create a logo, icon, poster, art, or image: **ALWAYS** read `SKILLS.md` first.
- **FIRST CHOICE**: Generate real AI artwork via Flux (`https://image.pollinations.ai/prompt/...&model=flux&nologo=true&width=1024&height=1024`) saved to `./output/<name>.png`, or if exact typography/transparency is required, create a rich multi-layer SVG (gradients, glow, shadows, bold 140px+ typography) and render to 2048×2048 PNG with `rsvg-convert` / `cairosvg`.
- **STRICTLY BANNED**: Ugly flat `PIL.ImageDraw.ellipse` circles and `ImageFont.load_default()` bitmap text!
