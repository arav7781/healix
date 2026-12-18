"""Fails if any compiled class uses invokedynamic, which the old dex tool can't convert.
Usage: python3 check_classes.py <classes dir>"""
import os, struct, sys

def has_indy(path):
    d = open(path, 'rb').read()
    i = 8
    n = struct.unpack('>H', d[i:i + 2])[0]
    i += 2
    k = 1
    while k < n:
        t = d[i]
        if t in (17, 18):          # CONSTANT_Dynamic, CONSTANT_InvokeDynamic
            return True
        if t == 1:
            i += 3 + struct.unpack('>H', d[i + 1:i + 3])[0]
        elif t in (3, 4):
            i += 5
        elif t in (5, 6):
            i += 9
            k += 1
        elif t in (7, 8, 16, 19, 20):
            i += 3
        elif t in (9, 10, 11, 12):
            i += 5
        elif t == 15:
            i += 4
        else:
            raise ValueError(f'{path}: unknown constant tag {t}')
        k += 1
    return False

bad = []
for root, _, files in os.walk(sys.argv[1]):
    for f in files:
        if f.endswith('.class') and has_indy(os.path.join(root, f)):
            bad.append(os.path.relpath(os.path.join(root, f), sys.argv[1]))
if bad:
    print('invokedynamic found in:', *bad, sep='\n  ')
    sys.exit(1)
print('ok: no invokedynamic')
