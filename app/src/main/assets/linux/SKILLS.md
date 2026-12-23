# Zero — Native Creative, Media, Audio & Piper TTS Skills (`SKILLS.md`)

> Made by **SHIVAM** · Built-in playbook for **Zero** inside the Linux terminal.
> Whenever the user asks for **motion graphics, videos, GIFs/WebPs, logos/posters, photo editing, sound effects (SFX), voiceovers (Piper TTS), audio, PDFs, or ZIP files**, read this guide and run clean, self-contained **native Python (`pillow` + `numpy` + `wave`), SVG (`rsvg-convert`), `ffmpeg`, and local `piper` TTS** scripts to produce real deliverable files.

---

## 0. Output & Delivery Rules
1. Always save finished files inside the current chat workspace (e.g. `./output/<name>.<ext>`).
2. Verify every generated file exists and is non-empty (`ls -lh ./output/`).
3. For media previews, generate a quick contact-sheet PNG (optional for video/animation) and report exact file name, dimensions/duration, and file size.
4. Keep temp frames in `./tmp_frames/` and clean them up after encoding.
5. **100% Native Local Pipeline:** Always use **Python (`PIL`/Pillow, `numpy`, `wave`), SVG (`rsvg-convert`), `ffmpeg`, and local Piper TTS** — never depend on third-party image generation websites.
6. If any package is missing in the terminal (e.g. older setup), quickly install it once:
```bash
apk add --no-cache python3 py3-pillow py3-numpy ffmpeg librsvg gcompat libstdc++ libgcc font-dejavu
```

---

## 1. Studio Logos, Icons, Banners & Posters (Native Python `PIL` + `numpy` / SVG → PNG)

### Hard Quality Rules
- ❌ **Never** use `ImageFont.load_default()` (tiny bitmap text). Always load a real bold `.ttf` such as `/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf` (or `LiberationSans-Bold.ttf`) at large size (`>= 120px` on a `1024px+` canvas).
- ❌ **Never** deliver a flat single-color circle or tiny `< 15 KB` placeholder.

### Option A — 4× Supersampled Procedural Logo / Poster (`PIL` + `numpy`)
1. Render at **2048×2048** (or 2×–4× target size), then downsample to `1024×1024` with `Image.LANCZOS` for razor-sharp anti-aliasing.
2. Layer stack:
   - Rich multi-stop radial/diagonal gradient backdrop (`numpy` meshgrid) or transparent RGBA if requested.
   - Ambient neon/soft glow layers (`ImageFilter.GaussianBlur(radius=60–90)` composited with `Image.alpha_composite`).
   - Crisp geometric mark with inner specular highlight + clean rim stroke.
   - Centered bold TTF typography with balanced tracking and soft drop shadow.

```python
import os, numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

os.makedirs("output", exist_ok=True)
S = 2048
yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
dist = np.sqrt((xx - S/2)**2 + (yy - S/2)**2) / (S * 0.7)
dist = np.clip(dist, 0.0, 1.0)
# Deep obsidian -> royal indigo radial gradient
r = (19 * (1 - dist) + 6 * dist).astype(np.uint8)
g = (27 * (1 - dist) + 11 * dist).astype(np.uint8)
b = (69 * (1 - dist) + 31 * dist).astype(np.uint8)
base = Image.fromarray(np.dstack([r, g, b]), "RGB").convert("RGBA")

# Soft cyan glow ring
glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
gd = ImageDraw.Draw(glow)
gd.ellipse([S*0.24, S*0.18, S*0.76, S*0.70], outline=(56, 189, 248, 220), width=56)
base = Image.alpha_composite(base, glow.filter(ImageFilter.GaussianBlur(radius=65)))

# Crisp ring mark
mark = Image.new("RGBA", (S, S), (0, 0, 0, 0))
md = ImageDraw.Draw(mark)
md.ellipse([S*0.24, S*0.18, S*0.76, S*0.70], outline=(56, 189, 248, 255), width=40)
base = Image.alpha_composite(base, mark)

# Bold typography
font_path = "/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf"
font = ImageFont.truetype(font_path, 190) if os.path.exists(font_path) else ImageFont.truetype("DejaVuSans-Bold.ttf", 190)
td = ImageDraw.Draw(base)
text = "ZERO"
bb = td.textbbox((0, 0), text, font=font)
tw, th = bb[2] - bb[0], bb[3] - bb[1]
td.text(((S - tw)/2, S*0.76), text, font=font, fill=(248, 250, 252, 255))

out = base.resize((1024, 1024), Image.LANCZOS)
out.save("output/logo.png", optimize=True)
```

### Option B — Studio Vector SVG → 2048×2048 PNG (`rsvg-convert` / `cairosvg`)
For razor-sharp geometric brand marks, transparent icons, and exact typography:
1. Build a multi-layer **SVG** (`viewBox="0 0 1024 1024"`) with `<linearGradient>` / `<radialGradient>`, `<filter>` glow/drop shadow, and clean bold typography.
2. Rasterize cleanly to PNG:
```bash
if command -v rsvg-convert >/dev/null; then
  rsvg-convert -w 2048 -h 2048 output/logo.svg -o output/logo.png
else
  python3 -c "import cairosvg; cairosvg.svg2png(url='output/logo.svg', write_to='output/logo.png', output_width=2048, output_height=2048)"
fi
```
3. Always deliver real `.png` / `.mp4` / `.gif` / `.wav` files — never just hand the user raw SVG code to convert manually.

---

## 2. Motion Graphics & Video Generation (`PIL` + `numpy` + `ffmpeg`)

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
import os, subprocess, math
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
    d.ellipse([W//2 - r, H//2 - r, W//2 + r, H//2 + r], outline=(56, 189, 248), width=10)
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
- **Add audio/voiceover to video:** `ffmpeg -y -i output/motion_loop.mp4 -i output/voiceover.wav -c:v copy -c:a aac -shortest output/final.mp4`
- **Add voiceover + background SFX mix:** `ffmpeg -y -i output/motion_loop.mp4 -i output/voiceover.wav -i output/sfx_bg.wav -filter_complex "[1:a]volume=1.0[v];[2:a]volume=0.25[b];[v][b]amix=inputs=2:duration=first[a]" -map 0:v -map "[a]" -c:v copy -c:a aac -shortest output/final.mp4`
- **Resize / optimize for mobile:** `ffmpeg -y -i in.mp4 -vf "scale=720:-2" -c:v libx264 -crf 23 -pix_fmt yuv420p -movflags +faststart output/mobile.mp4`
- **High-quality GIF:** `ffmpeg -y -i in.mp4 -vf "fps=15,scale=480:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse" output/anim.gif`
- **Video → Frames:** `ffmpeg -y -i in.mp4 tmp_frames/f_%04d.png`

---

## 3. Photo Editing & Graphic Design (`PIL` + `numpy`)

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

## 4. Sound Effects (SFX) & Audio Synthesis (`numpy` + `wave` + `ffmpeg`)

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

## 5. Offline Voiceover & Speech Synthesis (**Piper TTS** — Shared with Zero App!)

Zero uses **Piper TTS** stored at `/opt/piper/` and voices at `/opt/piper/voices/`.
**Important:** If you install Piper TTS into `/opt/piper/` and a voice into `/opt/piper/voices/`, the **Zero app automatically detects and activates it** in the chat speaker button too!

### Check if Piper TTS is Already Installed
```bash
ls -lh /opt/piper/piper /opt/piper/voices/*.onnx 2>/dev/null
```

### Install Piper TTS + Default Voice (Only if Missing & User Wants TTS / Voiceover)
```bash
apk add --no-cache gcompat libstdc++ libgcc curl tar
mkdir -p /opt/piper/voices

# 1. Official Piper aarch64 binary (~24.8 MB)
curl -fL "https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_aarch64.tar.gz" -o /opt/piper/piper_linux_aarch64.tar.gz
tar -xzf /opt/piper/piper_linux_aarch64.tar.gz -C /opt/piper --strip-components=1
rm -f /opt/piper/piper_linux_aarch64.tar.gz
chmod +x /opt/piper/piper

# 2. Download voice model + config (default: en_US-ryan-medium)
# Ryan (US Male, ~63 MB):
curl -fL "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx" -o /opt/piper/voices/en_US-ryan-medium.onnx
curl -fL "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx.json" -o /opt/piper/voices/en_US-ryan-medium.onnx.json

# Optional extra voices:
# Alan (UK Male):
#   https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alan/medium/en_GB-alan-medium.onnx
#   https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alan/medium/en_GB-alan-medium.onnx.json
# Pratham (Hindi Male):
#   https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx
#   https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx.json
```

### Generate Voiceover WAV & Mux into Video
```bash
mkdir -p output
VOICE=/opt/piper/voices/en_US-ryan-medium.onnx
echo "Hi, I am Zero. Your motion graphic is ready!" |   LD_LIBRARY_PATH=/opt/piper /opt/piper/piper   --model "$VOICE"   --espeak_data /opt/piper/espeak-ng-data   --output_file output/voiceover.wav

ls -lh output/voiceover.wav

# Combine with video:
ffmpeg -y -i output/motion_loop.mp4 -i output/voiceover.wav -c:v copy -c:a aac -shortest output/final_with_tts.mp4
```

---

## 6. Packaging & Multi-Format Deliverables (`zipfile`, CSV, Markdown, HTML)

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

---

## 7. Long Terminal Tasks & Auto Wake-Up (`bg_shell` — Save Credits!)
Whenever a Linux command may take longer than **~30 seconds** (builds, large downloads, `ffmpeg` renders, Piper TTS installs, etc.), **do NOT block or poll in a loop**:
- Call **`bg_shell`** with `action="start"`, `command="..."`, and an optional short `label`.
- Immediately end your turn so zero credits are wasted waiting.
- The moment the command finishes, Zero posts a **`System: Background shell · <label> [exit X]`** notification and **automatically wakes you up** in this chat with the exit code, elapsed time, and output tail (without interrupting active work).
- You can also use `action="status"`, `action="list"`, or `action="cancel"` with `id="bg-1"`.
