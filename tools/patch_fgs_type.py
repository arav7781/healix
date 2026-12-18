#!/usr/bin/env python3
"""
Rewrites one attribute in a compiled (binary) AndroidManifest.xml: the placeholder
android:priority on <service> becomes android:foregroundServiceType.

Why: Android 14 needs foregroundServiceType on a foreground service, but this build
uses the API 23 aapt, which doesn't know that attribute. The placeholder is compiled
with the value we want (0x40000000, "specialUse"); here only its attribute resource id
in the XML resource map is changed, from android:priority (0x0101001c) to
android:foregroundServiceType (0x01010599). android:priority is used nowhere else.

Usage: patch_fgs_type.py AndroidManifest.xml   (the binary file, edited in place)
"""
import struct
import sys

PRIORITY = 0x0101001C
FGS_TYPE = 0x01010599
RES_XML_RESOURCE_MAP_TYPE = 0x0180


def main(path):
    data = bytearray(open(path, "rb").read())
    typ, hsize, size = struct.unpack_from("<HHI", data, 0)
    assert typ == 0x0003, "not a binary XML file"
    off = hsize
    hits = 0
    while off < len(data):
        ctype, chsize, csize = struct.unpack_from("<HHI", data, off)
        if ctype == RES_XML_RESOURCE_MAP_TYPE:
            n = (csize - chsize) // 4
            for i in range(n):
                p = off + chsize + 4 * i
                (rid,) = struct.unpack_from("<I", data, p)
                if rid == PRIORITY:
                    struct.pack_into("<I", data, p, FGS_TYPE)
                    hits += 1
        off += csize
    if hits != 1:
        sys.exit(f"expected one android:priority in the resource map, found {hits}")
    open(path, "wb").write(data)
    print("foregroundServiceType set to specialUse")


if __name__ == "__main__":
    main(sys.argv[1])
