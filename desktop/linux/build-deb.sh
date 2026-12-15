#!/bin/sh
# Bina pakej .deb MieStorage. Guna: sh desktop/linux/build-deb.sh 1.0.0
set -e
VER="${1:-1.0.0}"
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="${2:-$HERE/../../dist}"
D="$(mktemp -d)/miestorage_${VER}_all"
mkdir -p "$D/DEBIAN" "$D/usr/bin" "$D/usr/share/miestorage" "$D/usr/share/applications" "$D/usr/share/icons/hicolor/scalable/apps" "$OUT"
cp "$HERE/main.py" "$HERE/../index.html" "$D/usr/share/miestorage/"
chmod 755 "$D/usr/share/miestorage/main.py"
printf '#!/bin/sh\nexec /usr/bin/python3 /usr/share/miestorage/main.py "$@"\n' > "$D/usr/bin/miestorage"
chmod 755 "$D/usr/bin/miestorage"
cp "$HERE/miestorage.desktop" "$D/usr/share/applications/"
cp "$HERE/miestorage.svg" "$D/usr/share/icons/hicolor/scalable/apps/"
cat > "$D/DEBIAN/control" <<CTRL
Package: miestorage
Version: $VER
Section: utils
Priority: optional
Architecture: all
Depends: python3, python3-gi, gir1.2-gtk-3.0, gir1.2-webkit2-4.1 | gir1.2-webkit2-4.0, xdg-user-dirs
Maintainer: Abang Mie <mohdrozaimi205@users.noreply.github.com>
Description: Penganalisis storan dengan animasi bar piksel
 Lihat apa yang guna ruang storan, tekan jenis untuk lihat fail terbesar,
 dan kosongkan cache atau Trash.
CTRL
printf '#!/bin/sh\ngtk-update-icon-cache -q /usr/share/icons/hicolor 2>/dev/null || true\nupdate-desktop-database -q 2>/dev/null || true\nexit 0\n' > "$D/DEBIAN/postinst"
chmod 755 "$D/DEBIAN/postinst"
dpkg-deb --root-owner-group --build "$D" "$OUT/MieStorage-Linux.deb"
