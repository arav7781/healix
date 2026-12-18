"""Rewrites an APK as a clean zip (same entries, same stored/deflated choice, no extra
fields), so zipalign can align it. aapt's remove/add leaves local headers that the
Debian zipalign mis-pads. Streams each entry, so a large built-in model is fine."""
import shutil
import sys
import zipfile

src, dst = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", allowZip64=True) as zout:
    for info in zin.infolist():
        out = zipfile.ZipInfo(info.filename, date_time=(1980, 1, 1, 0, 0, 0))
        out.compress_type = info.compress_type
        out.external_attr = info.external_attr
        out.file_size = info.file_size
        with zin.open(info) as r, zout.open(out, "w", force_zip64=info.file_size > 0x7FFFFFFF) as w:
            shutil.copyfileobj(r, w, 1 << 20)
