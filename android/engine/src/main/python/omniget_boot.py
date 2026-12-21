"""Android 完整版里 yt-dlp 的启动脚本（MIT，OmniGet 自己写的）。

libytdlp.so（ytdlp_launcher.c）初始化好 Python 以后运行 ``omniget_boot.main()``：
1. 装一个查找器：扩展模块（_ssl、_sqlite3、zlib……）打包在原生库目录里，名字是 ``libpy_<模块名>.so``。
   Android 10 起可写目录里的文件不该当代码加载，所以它们不跟标准库一起解压，留在安装器管的原生库目录里。
2. 把 sys.argv[0] 指的 yt-dlp zipapp 当 ``__main__`` 跑（和 ``python yt-dlp ...`` 一样）。
"""

import os
import sys
from importlib.machinery import ExtensionFileLoader, ModuleSpec, PathFinder


class NativeLibFinder:
    """顶层扩展模块 → <原生库目录>/libpy_<模块名>.so"""

    def __init__(self, libdir):
        self.libdir = libdir

    def find_spec(self, name, path=None, target=None):
        # lib-dynload 里的都是顶层模块；包里的子模块交给别的查找器
        if path is not None or '.' in name:
            return None
        f = os.path.join(self.libdir, f'libpy_{name}.so')
        if not os.path.isfile(f):
            return None
        return ModuleSpec(name, ExtensionFileLoader(name, f), origin=f)

    def invalidate_caches(self):
        pass


def install(libdir=None):
    libdir = libdir or os.environ.get('OMNIGET_ENGINE_LIBDIR')
    if not libdir or any(isinstance(f, NativeLibFinder) for f in sys.meta_path):
        return
    finder = NativeLibFinder(libdir)
    # 放在 PathFinder 前面：标准库目录里没有 lib-dynload，先问它是白找
    idx = next((i for i, f in enumerate(sys.meta_path) if f is PathFinder), len(sys.meta_path))
    sys.meta_path.insert(idx, finder)


# Optimasi Android: yt-dlp dijalankan dari zipapp, dan Python tidak bisa menyimpan bytecode (.pyc) di dalam zip,
# jadi setiap kali yt-dlp jalan (cek link, unduh) seluruh modulnya dikompilasi ulang. Di ponsel itu makan CPU dan baterai.
# Zipapp dibongkar sekali ke folder data App; sesudahnya Python menulis __pycache__ di sana dan run berikutnya
# langsung memuat .pyc. Kalau ada yang gagal, jalan seperti semula dari zip.
_KEEP_OLD_SECONDS = 24 * 3600


def _cleanup(base, keep):
    import shutil
    import time
    now = time.time()
    for name in os.listdir(base):
        if name == keep:
            continue
        path = os.path.join(base, name)
        try:
            age = now - os.stat(path).st_mtime
        except OSError:
            continue
        # versi lama dibiarkan sehari: unduhan yang masih jalan mungkin masih memuat modulnya
        limit = 3600 if name.startswith('.tmp-') else _KEEP_OLD_SECONDS
        if age > limit:
            shutil.rmtree(path, ignore_errors=True)


def unpacked_ytdlp(zpath):
    """Folder hasil bongkar zipapp yt-dlp (dengan cache .pyc), atau None kalau tidak bisa."""
    import shutil
    import tempfile
    import zipfile
    try:
        if os.environ.get('OMNIGET_YTDLP_NO_UNPACK') or not zipfile.is_zipfile(zpath):
            return None
        st = os.stat(zpath)
        base = os.path.join(sys.prefix, 'ytdlp-unpacked')
        key = f'{st.st_size:x}-{st.st_mtime_ns:x}'
        dest = os.path.join(base, key)
        done = os.path.join(dest, '.complete')
        if os.path.isfile(done):
            return dest
        os.makedirs(base, exist_ok=True)
        tmp = tempfile.mkdtemp(prefix='.tmp-', dir=base)
        root = os.path.realpath(tmp)
        try:
            with zipfile.ZipFile(zpath) as z:
                for info in z.infolist():
                    target = os.path.realpath(os.path.join(root, info.filename))
                    if target != root and not target.startswith(root + os.sep):
                        raise ValueError(f'path keluar folder: {info.filename}')
                if '__main__.py' not in z.namelist():
                    raise ValueError('tidak ada __main__.py')
                z.extractall(root)
            with open(os.path.join(root, '.complete'), 'w'):
                pass
            try:
                os.rename(root, dest)
            except OSError:
                # proses lain (unduhan paralel) sudah lebih dulu membongkar
                shutil.rmtree(root, ignore_errors=True)
                if not os.path.isfile(done):
                    return None
        except Exception:
            shutil.rmtree(root, ignore_errors=True)
            raise
        _cleanup(base, key)
        return dest
    except Exception:
        return None


def main():
    install()
    import runpy
    target = unpacked_ytdlp(sys.argv[0]) or sys.argv[0]
    runpy.run_path(target, run_name='__main__')
