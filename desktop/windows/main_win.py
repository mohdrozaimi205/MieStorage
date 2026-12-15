# MieStorage untuk Windows - penganalisis storan dengan bar piksel
import ctypes
import json
import os
import shutil
import sys
import threading
from ctypes import wintypes

import webview

HOME = os.path.expanduser('~')
ENV = os.environ
SYSDRIVE = ENV.get('SystemDrive', 'C:') + '\\'


def resource(name):
    base = getattr(sys, '_MEIPASS', os.path.dirname(os.path.abspath(__file__)))
    for p in (os.path.join(base, name), os.path.join(base, '..', name)):
        if os.path.exists(p):
            return os.path.abspath(p)
    return os.path.join(base, name)


def known_folder(guid, fallback):
    """Laluan sebenar folder Windows (ikut OneDrive/pindah lokasi)."""
    try:
        from uuid import UUID
        buf = ctypes.c_wchar_p()
        g = (ctypes.c_byte * 16).from_buffer_copy(UUID(guid).bytes_le)
        if ctypes.windll.shell32.SHGetKnownFolderPath(ctypes.byref(g), 0, None, ctypes.byref(buf)) == 0:
            p = buf.value
            ctypes.windll.ole32.CoTaskMemFree(buf)
            if p and os.path.isdir(p):
                return p
    except Exception:
        pass
    return os.path.join(HOME, fallback)


def categories():
    lad = ENV.get('LOCALAPPDATA', os.path.join(HOME, 'AppData', 'Local'))
    temp = ENV.get('TEMP', os.path.join(lad, 'Temp'))
    return [
        dict(id='apps', name='Apps', desc='Program Files dan app yang dipasang',
             paths=[ENV.get('ProgramFiles', 'C:\\Program Files'), ENV.get('ProgramFiles(x86)', 'C:\\Program Files (x86)'),
                    os.path.join(lad, 'Programs')]),
        dict(id='dev', name='Developer', desc='Projek dan alat coding',
             paths=[os.path.join(HOME, n) for n in ('.gradle', '.android', '.jdks', 'AndroidStudioProjects', 'source', '.npm', '.cargo')]
             + [os.path.join(lad, 'Android')]),
        dict(id='photos', name='Photos', desc='Gambar dan foto', paths=[known_folder('33E28130-4E1E-4676-835A-98395C3BC3BB', 'Pictures')]),
        dict(id='videos', name='Videos', desc='Video dan rakaman skrin', paths=[known_folder('18989B1D-99B5-455B-841C-AB7C74E4DDFC', 'Videos')]),
        dict(id='music', name='Music', desc='Lagu dan audio', paths=[known_folder('4BD8D571-6D19-48D3-BE97-422220080E43', 'Music')]),
        dict(id='docs', name='Documents', desc='Dokumen dan fail kerja', paths=[known_folder('FDD39AD0-238F-46AF-ADB4-6C85480369C7', 'Documents')]),
        dict(id='down', name='Downloads', desc='Fail yang dimuat turun', paths=[known_folder('374DE290-123F-4565-9164-39C4925E467B', 'Downloads')]),
        dict(id='cache', name='Caches', desc='Fail sementara, app akan bina semula bila perlu',
             paths=[temp, os.path.join(lad, 'Microsoft', 'Windows', 'INetCache'), os.path.join(lad, 'CrashDumps')]),
        dict(id='trash', name='Recycle Bin', desc='Fail yang dah dipadam', paths=[]),
    ]


def pretty(p):
    return '~' + p[len(HOME):] if p.lower().startswith(HOME.lower()) else p


def tree_size(path):
    total = 0
    stack = [path]
    while stack:
        d = stack.pop()
        try:
            with os.scandir(d) as it:
                for e in it:
                    try:
                        if e.is_symlink():
                            continue
                        if e.is_dir(follow_symlinks=False):
                            stack.append(e.path)
                        else:
                            total += e.stat(follow_symlinks=False).st_size
                    except OSError:
                        pass
        except OSError:
            pass
    return total


def du(path):
    """(jumlah, [(saiz, anak)]) untuk satu folder."""
    if not os.path.isdir(path):
        return 0, []
    total, kids = 0, []
    try:
        with os.scandir(path) as it:
            entries = list(it)
    except OSError:
        return 0, []
    for e in entries:
        try:
            if e.is_symlink():
                continue
            s = tree_size(e.path) if e.is_dir(follow_symlinks=False) else e.stat(follow_symlinks=False).st_size
        except OSError:
            continue
        total += s
        kids.append((s, e.path))
    return total, kids


class SHQUERYRBINFO(ctypes.Structure):
    _fields_ = [('cbSize', wintypes.DWORD), ('i64Size', ctypes.c_longlong), ('i64NumItems', ctypes.c_longlong)]


def recycle_size():
    try:
        info = SHQUERYRBINFO()
        info.cbSize = ctypes.sizeof(info)
        if ctypes.windll.shell32.SHQueryRecycleBinW(None, ctypes.byref(info)) == 0:
            return int(info.i64Size)
    except Exception:
        pass
    return 0


def disk():
    d = shutil.disk_usage(SYSDRIVE)
    return dict(total=d.total, used=d.used)


class Api:
    def __init__(self):
        self._window = None
        self._busy = False

    def _emit(self, obj):
        if self._window:
            try:
                self._window.evaluate_js('onMsg(%s)' % json.dumps(obj))
            except Exception:
                pass

    def send(self, text):
        try:
            m = json.loads(text)
        except Exception:
            return
        a = m.get('action')
        if a == 'scan' and not self._busy:
            threading.Thread(target=self._scan, daemon=True).start()
        elif a == 'clean' and not self._busy:
            threading.Thread(target=self._clean, args=(m.get('id'),), daemon=True).start()
        elif a == 'open' and m.get('path'):
            p = m['path']
            if p.startswith('~'):
                p = HOME + p[1:]
            try:
                os.startfile(p)
            except Exception:
                pass

    def _measure(self, cat):
        if cat['id'] == 'trash':
            return recycle_size(), []
        seen, total, kids = set(), 0, []
        for p in cat['paths']:
            rp = os.path.normcase(os.path.realpath(p))
            if rp in seen or not os.path.isdir(p):
                continue
            seen.add(rp)
            self._emit(dict(type='progress', path=pretty(p)))
            t, k = du(p)
            total += t
            kids += k
        kids.sort(reverse=True)
        return total, [dict(path=pretty(p), size=s) for s, p in kids[:6] if s > 0]

    def _scan(self):
        self._busy = True
        try:
            cats = categories()
            self._emit(dict(type='start', disk=disk(),
                           cats=[dict(id=c['id'], name=c['name'], desc=c['desc']) for c in cats]))
            summed = 0
            for c in cats:
                total, items = self._measure(c)
                summed += total
                self._emit(dict(type='cat', id=c['id'], size=total, items=items))
            d = disk()
            self._emit(dict(type='done', disk=d, system=max(0, d['used'] - summed)))
        finally:
            self._busy = False

    def _wipe_children(self, folder):
        if not os.path.isdir(folder):
            return
        for name in os.listdir(folder):
            p = os.path.join(folder, name)
            try:
                if os.path.isdir(p) and not os.path.islink(p):
                    shutil.rmtree(p, ignore_errors=True)
                else:
                    os.remove(p)
            except Exception:
                pass

    def _clean(self, cid):
        cat = next((c for c in categories() if c['id'] == cid), None)
        if not cat or cid not in ('cache', 'trash'):
            return
        self._busy = True
        try:
            before = disk()['used']
            if cid == 'cache':
                for p in cat['paths']:
                    self._wipe_children(p)
            else:
                try:
                    # 1|2|4 = tanpa pengesahan, tanpa progress, tanpa bunyi
                    ctypes.windll.shell32.SHEmptyRecycleBinW(None, None, 7)
                except Exception:
                    pass
            total, items = self._measure(cat)
            d = disk()
            self._emit(dict(type='cleaned', id=cid, size=total, items=items, disk=d,
                           freed=max(0, before - d['used'])))
        finally:
            self._busy = False


def main():
    api = Api()
    win = webview.create_window('MieStorage', url=resource('index.html'), js_api=api,
                                width=880, height=620, min_size=(720, 520), background_color='#0E0E10')
    api._window = win
    webview.start()


if __name__ == '__main__':
    main()
