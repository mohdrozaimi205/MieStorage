#!/usr/bin/python3
# MieStorage - penganalisis storan gaya macOS untuk Linux (Cutefish)
import gi, os, json, shutil, subprocess, threading

gi.require_version('Gtk', '3.0')
try:
    gi.require_version('WebKit2', '4.1')
except ValueError:
    gi.require_version('WebKit2', '4.0')
from gi.repository import Gtk, WebKit2, GLib

HOME = os.path.expanduser('~')
HERE = os.path.dirname(os.path.abspath(__file__))


def xdg(name, fallback):
    try:
        p = subprocess.run(['xdg-user-dir', name], capture_output=True,
                           text=True, timeout=3).stdout.strip()
        if p and os.path.realpath(p) != os.path.realpath(HOME) and os.path.isdir(p):
            return p
    except Exception:
        pass
    return os.path.join(HOME, fallback)


def categories():
    h = HOME
    return [
        dict(id='apps', name='Apps', desc='App sistem, Flatpak dan Snap',
             paths=['/usr', '/opt', '/var/lib/flatpak', h + '/.local/share/flatpak', '/snap']),
        dict(id='dev', name='Developer', desc='Projek dan alat coding',
             paths=[h + '/Projek', h + '/projects', h + '/Projects', h + '/git', h + '/.npm',
                    h + '/.cargo', h + '/.rustup', h + '/.gradle', h + '/Android',
                    h + '/.android', h + '/go', h + '/.local/lib']),
        dict(id='photos', name='Photos', desc='Gambar dan foto', paths=[xdg('PICTURES', 'Pictures')]),
        dict(id='videos', name='Videos', desc='Video dan rakaman skrin', paths=[xdg('VIDEOS', 'Videos')]),
        dict(id='music', name='Music', desc='Lagu dan audio', paths=[xdg('MUSIC', 'Music')]),
        dict(id='docs', name='Documents', desc='Dokumen dan fail kerja', paths=[xdg('DOCUMENTS', 'Documents')]),
        dict(id='down', name='Downloads', desc='Fail yang dimuat turun', paths=[xdg('DOWNLOAD', 'Downloads')]),
        dict(id='cache', name='Caches', desc='App akan bina semula bila perlu',
             paths=[h + '/.cache', '/var/cache/apt/archives']),
        dict(id='trash', name='Trash', desc='Fail yang dah dipadam',
             paths=[h + '/.local/share/Trash']),
    ]


def pretty(p):
    return '~' + p[len(HOME):] if p.startswith(HOME) else p


def du(path):
    """Pulangkan (jumlah_bait, [(bait, laluan_anak), ...])"""
    if not os.path.exists(path):
        return 0, []
    try:
        out = subprocess.run(['du', '-x', '-B1', '-d1', path], capture_output=True,
                             text=True, timeout=600).stdout
    except Exception:
        return 0, []
    total, kids = 0, []
    real = os.path.realpath(path)
    for line in out.splitlines():
        try:
            size, p = line.split('\t', 1)
            size = int(size)
        except ValueError:
            continue
        if os.path.realpath(p) == real:
            total = size
        else:
            kids.append((size, p))
    return total, kids


def disk():
    d = shutil.disk_usage('/')
    return dict(total=d.total, used=d.used)


class App:
    def __init__(self):
        self.busy = False
        s = Gtk.Settings.get_default()
        if s:
            s.set_property('gtk-application-prefer-dark-theme', True)
        self.win = Gtk.Window(title='MieStorage')
        self.win.set_default_size(860, 600)
        self.win.set_icon_name('miestorage')
        self.win.connect('destroy', Gtk.main_quit)
        ucm = WebKit2.UserContentManager()
        ucm.register_script_message_handler('app')
        ucm.connect('script-message-received::app', self.on_msg)
        self.web = WebKit2.WebView.new_with_user_content_manager(ucm)
        self.web.get_settings().set_enable_developer_extras(False)
        self.web.connect('context-menu', lambda *a: True)
        self.web.load_uri('file://' + os.path.join(HERE, 'index.html'))
        self.win.add(self.web)
        self.win.show_all()

    # ---------- Python -> JS ----------
    def _js(self, code):
        try:
            self.web.evaluate_javascript(code, -1, None, None, None, None, None)
        except (AttributeError, TypeError):
            self.web.run_javascript(code, None, None, None)
        return False

    def send(self, obj):
        GLib.idle_add(self._js, 'onMsg(%s)' % json.dumps(obj))

    # ---------- JS -> Python ----------
    def on_msg(self, mgr, res):
        try:
            v = res.get_js_value()
        except AttributeError:
            v = res
        try:
            m = json.loads(v.to_string())
        except Exception:
            return
        a = m.get('action')
        if a == 'scan' and not self.busy:
            threading.Thread(target=self.scan, daemon=True).start()
        elif a == 'clean' and not self.busy:
            threading.Thread(target=self.clean, args=(m.get('id'),), daemon=True).start()
        elif a == 'open' and m.get('path'):
            p = m['path'].replace('~', HOME, 1) if m['path'].startswith('~') else m['path']
            subprocess.Popen(['xdg-open', p], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    # ---------- Imbasan ----------
    def measure(self, cat):
        seen, total, kids = set(), 0, []
        for p in cat['paths']:
            rp = os.path.realpath(p)
            if rp in seen or not os.path.exists(p):
                continue
            seen.add(rp)
            self.send(dict(type='progress', path=pretty(p)))
            t, k = du(p)
            total += t
            kids += k
        kids.sort(reverse=True)
        items = [dict(path=pretty(p), size=s) for s, p in kids[:6] if s > 0]
        return total, items

    def scan(self):
        self.busy = True
        cats = categories()
        self.send(dict(type='start', disk=disk(),
                       cats=[dict(id=c['id'], name=c['name'], desc=c['desc']) for c in cats]))
        summed = 0
        for c in cats:
            total, items = self.measure(c)
            summed += total
            self.send(dict(type='cat', id=c['id'], size=total, items=items))
        d = disk()
        self.send(dict(type='done', disk=d, system=max(0, d['used'] - summed)))
        self.busy = False

    # ---------- Kosongkan ----------
    def wipe_children(self, folder):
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

    def clean(self, cid):
        cat = next((c for c in categories() if c['id'] == cid), None)
        if not cat or cid not in ('cache', 'trash'):
            return
        self.busy = True
        before = disk()['used']
        if cid == 'cache':
            self.wipe_children(HOME + '/.cache')
            apt, _ = du('/var/cache/apt/archives')
            if apt > 50 * 1024 * 1024 and shutil.which('pkexec'):
                try:
                    subprocess.run(['pkexec', 'apt-get', 'clean'], timeout=300)
                except Exception:
                    pass
        else:
            for sub in ('files', 'info', 'expunged'):
                self.wipe_children(HOME + '/.local/share/Trash/' + sub)
        total, items = self.measure(cat)
        d = disk()
        self.send(dict(type='cleaned', id=cid, size=total, items=items, disk=d,
                       freed=max(0, before - d['used'])))
        self.busy = False


if __name__ == '__main__':
    App()
    Gtk.main()
