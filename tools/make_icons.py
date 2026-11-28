"""Generates the launcher icon PNGs (run once, outputs are committed)."""
import os, sys
from PIL import Image, ImageDraw, ImageFont

SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
root = sys.argv[1]
font_path = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
for name, s in SIZES.items():
    S = s * 4
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, S - 1, S - 1], radius=S * 0.22, fill=(20, 90, 50, 255))
    # back card
    d.rounded_rectangle([S*.18, S*.16, S*.62, S*.80], radius=S*.05, fill=(30, 77, 155, 255), outline=(255,255,255,255), width=int(S*.02))
    # front card
    d.rounded_rectangle([S*.38, S*.22, S*.82, S*.86], radius=S*.05, fill=(255, 255, 255, 255), outline=(180,180,180,255), width=int(S*.01))
    f = ImageFont.truetype(font_path, int(S * .30))
    d.text((S*.60, S*.54), "♥", font=f, fill=(198, 40, 40, 255), anchor="mm")
    f2 = ImageFont.truetype(font_path, int(S * .11))
    d.text((S*.45, S*.31), "A", font=f2, fill=(198, 40, 40, 255), anchor="mm")
    out = os.path.join(root, "mipmap-" + name)
    os.makedirs(out, exist_ok=True)
    img.resize((s, s), Image.LANCZOS).save(os.path.join(out, "ic_launcher.png"))
