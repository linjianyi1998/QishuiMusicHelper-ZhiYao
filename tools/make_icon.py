#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成带「知遥」署名的启动图标（纯 Pillow，无需外部素材）。"""
import os
from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   "app", "src", "main", "res", "mipmap-hdpi", "ic_launcher.png")
SIZE = 192

img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
px = img.load()
for y in range(SIZE):
    for x in range(SIZE):
        t = (x + y) / (2.0 * SIZE)
        r = int(255 - 12 * t)
        g = int(90 - 46 * t)
        b = int(95 - 20 * t)
        px[x, y] = (r, g, b, 255)

d = ImageDraw.Draw(img)
# 圆角遮罩
mask = Image.new("L", (SIZE, SIZE), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, SIZE - 1, SIZE - 1), radius=42, fill=255)
img.putalpha(mask)

# 白色音符
d = ImageDraw.Draw(img)
d.ellipse((52, 108, 92, 148), fill=(255, 255, 255, 255))
d.ellipse((104, 94, 144, 134), fill=(255, 255, 255, 255))
d.rectangle((84, 54, 94, 130), fill=(255, 255, 255, 255))
d.rectangle((136, 40, 146, 116), fill=(255, 255, 255, 255))
d.polygon([(84, 54), (146, 40), (146, 62), (84, 76)], fill=(255, 255, 255, 255))

# 右下角署名「知遥」
font_path = r"C:\Windows\Fonts\msyhbd.ttc"
if not os.path.exists(font_path):
    font_path = r"C:\Windows\Fonts\msyh.ttc"
try:
    font = ImageFont.truetype(font_path, 26)
    d.text((124, 150), "知遥", fill=(255, 255, 255, 235), font=font)
except Exception:
    pass

os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT, "PNG")
print("icon ->", OUT)
