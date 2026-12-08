"""Make real phone screenshots acceptable to Google Play.

Play rules: JPEG or 24-bit PNG (no alpha), 320-3840 px per side, and the long side
may be at most 2x the short side. Many phones are 20:9 (taller than 2:1), so this
script pads the sides with the screenshot's own background colour instead of cropping.

Usage:  python fit_screenshots.py      (needs: pip install pillow)
Input:  ../screenshots/real/*.png      Output: ../screenshots/real-fitted/*.png
"""
import glob, os
from PIL import Image

src = os.path.join(os.path.dirname(__file__), "..", "screenshots", "real")
dst = os.path.join(os.path.dirname(__file__), "..", "screenshots", "real-fitted")
os.makedirs(dst, exist_ok=True)
for path in sorted(glob.glob(os.path.join(src, "*.png"))):
    im = Image.open(path).convert("RGB")
    w, h = im.size
    if h > 2 * w:                      # too tall: widen the canvas
        new_w = (h + 1) // 2
        canvas = Image.new("RGB", (new_w, h), im.getpixel((4, h // 2)))
        canvas.paste(im, ((new_w - w) // 2, 0))
        im = canvas
    im.save(os.path.join(dst, os.path.basename(path)), "PNG", optimize=True)
    print(os.path.basename(path), im.size)
