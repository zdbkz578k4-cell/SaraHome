#!/usr/bin/env python3
"""PNG weather pictures -> drawable-nodpi/wx_*.webp (names with "_", as Android wants)."""
import os
import sys
from PIL import Image

src, out = sys.argv[1:3]
for f in sorted(os.listdir(src)):
    if f.endswith('.png'):
        name = 'wx_' + f[:-4].replace('-fill', '').replace('-', '_') + '.webp'
        Image.open(os.path.join(src, f)).save(os.path.join(out, name), 'WEBP', quality=90, method=6)
        print(name, os.path.getsize(os.path.join(out, name)))
