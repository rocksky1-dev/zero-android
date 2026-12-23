# Zero — Creative, Media & File Generation Skills (`SKILLS.md`)

> Made by **SHIVAM** · Built-in playbook for **Zero** inside the Linux terminal.
> Whenever the user asks for **motion graphics, videos, GIFs/WebPs, photo editing, sound effects (SFX), audio, PDFs, or ZIP files**, read this guide and run clean, self-contained Python + `ffmpeg` scripts to produce real deliverable files.

---

## 0. Output & Delivery Rules
1. Always save finished files inside the current chat workspace (e.g. `./output/<name>.<ext>`).
2. Verify every generated file exists and is non-empty (`ls -lh ./output/`).
3. For media previews, generate a quick contact-sheet PNG (optional for video/animation) and report exact file name, dimensions/duration, and file size.
4. Keep temp frames in `./tmp_frames/` and clean them up after encoding.

---

## 0.5. REAL AI Image & Pro Logo Generation (STRICT — READ FIRST!)

**NEVER** draw ugly flat blue circles with `PIL.ImageDraw.ellipse()` and **NEVER** use `ImageFont.load_default()` (tiny 10px bitmap text) for logos, icons, banners, or illustrations!

### Option A — Real AI Image Generation (Flux / Diffusion) — **FIRST CHOICE for Logos, Art, Mascots, Wallpapers, 3D Icons**
Use a real AI image generator directly via `curl` (no Pillow blobs!):

```bash
mkdir -p output
PROMPT="sleek futuristic minimalist geometric logo for brand Zero, glowing electric cyan and royal blue 3D metallic glass ring symbolizing zero, dark obsidian studio background, crisp vector-inspired composition, dramatic rim lighting, ultra sharp, centered, Behance dribbble style, no gibberish text"
ENC=$(python3 -c "import urllib.parse,sys; print(urllib.parse.quote(sys.argv[1]))" "$PROMPT")
curl -fsSL "https://image.pollinations.ai/prompt/${ENC}?width=1024&height=1024&model=flux&nologo=true&seed=$((RANDOM))" -o output/logo.png
ls -lh output/logo.png
file output/logo.png
```
- Always verify `output/logo.png` is a real PNG/JPEG (`> 40 KB`), NOT an HTML error page.
- If the user has a Hugging Face / OpenAI / Stability / Gemini API key configured in env, prefer that API first.
- If the user explicitly asks for exact text spelling in a logo, either (a) generate the clean icon mark with Flux **without text**, then composite crisp bold TTF typography below it (Option B), OR (b) build a clean layered **SVG** and rasterize it!

### Option B — Studio Vector SVG → 2048×2048 PNG (Exact Typography, Geometric Brand Marks, Transparent Icons)
When exact spelling, transparent backgrounds, or razor-sharp geometric brand marks are requested:
1. Design a multi-layer **SVG** (`viewBox="0 0 1024 1024"`) with:
   - Smooth `<linearGradient>` / `<radialGradient>` fills (rich depth, never flat `#007BFF` circle!)
   - `<filter>` soft drop shadow / outer glow (`feGaussianBlur` + `feOffset`)
   - Clean bold geometric typography (`font-size="140"`+, `font-weight="800"`, `letter-spacing="10"`)
   - Balanced negative space and strong visual hierarchy
2. Rasterize cleanly to **2048×2048 PNG** (`cairosvg` or `rsvg-convert` or `inkscape`):
```bash
# Install once if missing (quick & tiny)
(command -v rsvg-convert >/dev/null || python3 -c "import cairosvg" 2>/dev/null) || apk add -q librsvg >/dev/null 2>&1
if command -v rsvg-convert >/dev/null; then
  rsvg-convert -w 2048 -h 2048 output/logo.svg -o output/logo.png
else
  python3 -c "import cairosvg; cairosvg.svg2png(url='output/logo.svg', write_to='output/logo.png', output_width=2048, output_height=2048)"
fi
```
3. **Hard Bans (NEVER DO THESE)**:
   - ❌ `ImageFont.load_default()` — strictly banned! Always use real bold `.ttf` (`DejaVuSans-Bold.ttf` / Google Fonts) at `>= 120px` on a `1024px+` canvas.
   - ❌ Flat single-color circle + thin white ring + random bar — strictly banned!
   - ❌ Delivering a tiny `< 15 KB` placeholder or unverified file.

---

## 1. Motion Graphics & Video Generation (`PIL` + `numpy` + `ffmpeg`)

### Best Defaults
- **MP4 (universal Android/social playback):** H.264 (`libx264`), `-pix_fmt yuv420p`, `-crf 20`, `-movflags +faststart`, `30 fps`.
- **Transparent Stickers / App Animations:** Animated **WebP** (`libwebp`, `-lossless 0 -q:v 85`) or **GIF** (`palettegen` + `paletteuse`).
- **Smooth Motion Curves:** Always use easing instead of linear motion.

```python
import math

def ease_out_cubic(t):
    t = max(0.0, min(1.0, t))
    return 1.0 - (1.0 - t) ** 3

def ease_in_out(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3.0 - 2.0 * t)
```

### Render Frames → Seamless MP4 Loop
```python
import os, subprocess
from PIL import Image, ImageDraw

os.makedirs("tmp_frames", exist_ok=True)
os.makedirs("output", exist_ok=True)
W, H, FPS, SEC = 720, 1280, 30, 4
N = FPS * SEC

for i in range(N):
    t = i / FPS
    phase = 2 * math.pi * (t / SEC)
    img = Image.new("RGB", (W, H), (10, 18, 40))
    d = ImageDraw.Draw(img)
    r = int(120 + 35 * math.sin(phase * 2))
    d.ellipse([W//2 - r, H//2 - r, W//2 + r, H//2 + r], outline=(70, 160, 255), width=8)
    img.save(f"tmp_frames/f_{i:04d}.png")

subprocess.run([
    "ffmpeg", "-y", "-framerate", str(FPS),
    "-i", "tmp_frames/f_%04d.png",
    "-c:v", "libx264", "-pix_fmt", "yuv420p",
    "-preset", "medium", "-crf", "20", "-movflags", "+faststart",
    "output/motion_loop.mp4"
], check=True)
```

### Useful `ffmpeg` One-Liners
- **Add audio to video:** `ffmpeg -y -i video.mp4 -i audio.wav -c:v copy -c:a aac -shortest output/final.mp4`
- **Resize / optimize for mobile:** `ffmpeg -y -i in.mp4 -vf "scale=720:-2" -c:v libx264 -crf 23 -pix_fmt yuv420p -movflags +faststart output/mobile.mp4`
- **High-quality GIF:** `ffmpeg -y -i in.mp4 -vf "fps=15,scale=480:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse" output/anim.gif`
- **Video → Frames:** `ffmpeg -y -i in.mp4 tmp_frames/f_%04d.png`

---

## 2. Photo Editing & Graphic Design (`PIL` + `numpy`)

### Smooth Background Removal (White / Solid Chroma Key)
```python
import numpy as np
from PIL import Image

def remove_white_bg(src_path, dst_path, lo=218, hi=246):
    arr = np.array(Image.open(src_path).convert("RGBA"))
    r, g, b, a = arr[:,:,0].astype(float), arr[:,:,1].astype(float), arr[:,:,2].astype(float), arr[:,:,3].astype(float)
    whiteness = np.minimum(np.minimum(r, g), b)
    new_a = np.where(whiteness > hi, 0, np.where(whiteness > lo, (hi - whiteness) / (hi - lo) * 255.0, a))
    arr[:,:,3] = np.clip(new_a, 0, 255).astype(np.uint8)
    out = Image.fromarray(arr, "RGBA")
    bbox = out.getbbox()
    if bbox:
        out = out.crop(bbox)
    out.save(dst_path)
```

### Common Photo Operations
- **Sharpen / Contrast / Color Grade:** `ImageEnhance.Contrast(im).enhance(1.15)`, `ImageEnhance.Color(im).enhance(1.20)`, `ImageEnhance.Sharpness(im).enhance(1.10)`.
- **Neon Glow / Soft Shadow:** Draw shape on an RGBA overlay → `.filter(ImageFilter.GaussianBlur(radius=16))` → `Image.alpha_composite(base, glow)`.
- **Rounded Card / Avatar Crop:** Draw filled rounded rectangle on an `"L"` mask → `im.putalpha(mask)`.
- **Clean Contact Sheet:** Paste multiple resized thumbnails into a grid PNG to inspect frames quickly.

---

## 3. Sound Effects (SFX) & Audio Synthesis (`numpy` + `wave` + `ffmpeg`)

### Generate Crisp UI Click, Chime, Whoosh & Bass Drop (Pure Python, Zero Extra Deps)
```python
import numpy as np, wave

SR = 44100

def save_wav(path, samples):
    samples = np.clip(samples, -1.0, 1.0)
    pcm = (samples * 32767).astype(np.int16)
    with wave.open(path, "w") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())

# 1. Clean UI Pop / Tap Click
t = np.linspace(0, 0.08, int(SR * 0.08), False)
click = np.sin(2 * np.pi * (950 * np.exp(-t * 28)) * t) * np.exp(-t * 45)
save_wav("output/sfx_click.wav", click)

# 2. Smooth Notification Chime (C5 -> E5 -> G5)
def tone(freq, dur):
    tt = np.linspace(0, dur, int(SR * dur), False)
    return np.sin(2 * np.pi * freq * tt) * np.exp(-tt * 6.5) * 0.5
chime = np.concatenate([tone(523.25, 0.14), tone(659.25, 0.14), tone(783.99, 0.28)])
save_wav("output/sfx_chime.wav", chime)

# 3. Cinematic Whoosh (filtered noise sweep)
dur = 0.55
tt = np.linspace(0, dur, int(SR * dur), False)
noise = np.random.uniform(-1, 1, len(tt))
env = np.sin(np.pi * (tt / dur)) ** 1.8
# Simple moving-average softening
kernel = np.ones(18) / 18.0
whoosh = np.convolve(noise, kernel, mode="same") * env * 0.9
save_wav("output/sfx_whoosh.wav", whoosh)

# 4. Punchy Bass Drop
dur = 0.65
tt = np.linspace(0, dur, int(SR * dur), False)
freq = 140 * np.exp(-tt * 4.2) + 36
drop = np.sin(2 * np.pi * np.cumsum(freq) / SR) * np.exp(-tt * 3.5) * 0.85
save_wav("output/sfx_bass_drop.wav", drop)
```

### Convert & Mix Audio with `ffmpeg`
- **WAV → MP3:** `ffmpeg -y -i output/sfx_chime.wav -codec:a libmp3lame -qscale:a 2 output/sfx_chime.mp3`
- **Mix 2 tracks:** `ffmpeg -y -i a.wav -i b.wav -filter_complex amix=inputs=2:duration=longest output/mix.wav`
- **Normalize loudness:** `ffmpeg -y -i in.wav -af loudnorm output/normalized.wav`

---

## 4. Packaging & Multi-Format Deliverables (`zipfile`, CSV, Markdown, HTML)

### Pack Any Output Folder into a Clean `.zip`
```python
import os, zipfile

def zip_folder(folder, zip_path):
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as zf:
        for root, _, files in os.walk(folder):
            for fn in files:
                full = os.path.join(root, fn)
                zf.write(full, os.path.relpath(full, folder))

zip_folder("output", "output/zero_deliverables.zip")
```

### Checklist Before Replying to User
- Output file exists at expected path and size > 0 bytes.
- Video plays cleanly (`yuv420p`, `+faststart`, even width/height).
- Transparent PNG/WebP has clean alpha edges (no ugly white/green halo).
- Audio clips cleanly without harsh distortion (`np.clip(-1.0, 1.0)`).
- Always summarize exact output filename(s), format, resolution/duration, and file size.


## Pro Logo & Brand Graphic Recipe (4× Supersampled PNG — Studio Quality)
When asked for a logo, app icon, banner, or poster PNG (never refuse!):
1. Render canvas at **2048×2048** (or `2×–4×` target size), then downsample to `1024×1024` with `Image.LANCZOS` for razor-sharp anti-aliasing.
2. Layer stack:
   - Deep dark radial or diagonal multi-stop gradient backdrop (e.g. `#060B1F → #131B45 → #2B1760`) OR transparent RGBA background if requested.
   - Subtle ambient glow rings (`GaussianBlur(radius=90)`) in electric cyan (`#38BDF8`), royal blue (`#2563EB`), and violet (`#8B5CF6`).
   - Crisp geometric mark (hexagon/squircle/interlocking vector ring) with inner glossy specular highlight + subtle rim stroke.
   - Modern bold typography centered with balanced tracking and soft drop shadow (load DejaVuSans-Bold / LiberationSans-Bold or fallback gracefully).
3. Save with `img.save("logo.png", optimize=True)` and verify file size > 20 KB before returning.
4. Always use real PNG/MP4/GIF/WAV output files — never just hand the user raw SVG code and ask them to convert it online!
