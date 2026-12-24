import sys, zipfile
src, dst = sys.argv[1], sys.argv[2]
drop = ('share/man/', 'share/doc/', 'share/info/')
zi = zipfile.ZipFile(src)
zo = zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED, compresslevel=9)
for e in zi.infolist():
    if e.filename.startswith(drop): continue
    data = zi.read(e)
    if e.filename == 'SYMLINKS.txt':
        lines = data.decode().splitlines()
        lines = [l for l in lines if not l.split('←', 1)[1][2:].startswith(drop)]
        data = ('\n'.join(lines) + '\n').encode()
    zo.writestr(e, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
zo.close()
