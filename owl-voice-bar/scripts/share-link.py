#!/usr/bin/env python3
import base64
import re
import sys
import zlib

BASE = "https://simonschubert.github.io/omarchy-widgets/w#owl1."


def link(path):
    text = open(path, encoding="utf-8").read()
    text = re.sub(r"^\s*(page|order):.*\n", "", text, flags=re.M)
    raw = zlib.compressobj(9, zlib.DEFLATED, -15)
    data = raw.compress(text.encode()) + raw.flush()
    return BASE + base64.urlsafe_b64encode(data).decode().rstrip("=")


if __name__ == "__main__":
    for p in sys.argv[1:]:
        print(p)
        print(link(p))
