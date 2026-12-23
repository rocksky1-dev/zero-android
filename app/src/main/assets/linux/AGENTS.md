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
