"""Validate the checked-in Fastlane listing and native icons offline, using Python 3."""
import re
import struct
import zlib
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
LISTING = ROOT / "fastlane/metadata/android"
PNG_HEADER = b"\x89PNG\r\n\x1a\n"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def setting(file, key):
    text = (ROOT / file).read_text(encoding="utf-8")
    match = re.search(rf'^\s*{key}\s*=\s*"?([0-9.]+)"?\s*$', text, re.M)
    require(match, f"Missing {key} in {file}")
    return match[1]


def png(data, label):
    require(data.startswith(PNG_HEADER), f"Invalid PNG header in {label}")
    offset = len(PNG_HEADER)
    size = None
    image_data = False
    while offset + 12 <= len(data):
        length, kind = struct.unpack_from(">I4s", data, offset)
        end = offset + 8 + length
        require(end + 4 <= len(data), f"Short PNG chunk in {label}")
        crc = struct.unpack_from(">I", data, end)[0]
        require(crc == zlib.crc32(data[offset + 4:end]), f"PNG checksum failed in {label}")
        if kind == b"IHDR":
            size = struct.unpack_from(">II", data, offset + 8)
        if kind == b"IDAT" and length:
            image_data = True
        offset = end + 4
        if kind == b"IEND":
            require(image_data and size and offset == len(data), f"Incomplete PNG in {label}")
            return size
    raise ValueError(f"Unfinished PNG in {label}")


def check_png(path, size):
    data = path.read_bytes()
    require(png(data, path) == size, f"Expected {size} in {path}")
    return data


def check_icons():
    resources = ROOT / "app/src/main/res"
    source = (ROOT / "shared/src/main/kotlin/dev/klaiber/cirrus/ui/CirrusMark.kt").read_text()
    contours = re.findall(r'const val (?:CLOUD|HORIZON) = "(.*?)"', source)
    require(len(contours) == 2, "Both icon contours are required")
    for resource in ("ic_launcher_foreground.xml", "ic_notification.xml"):
        vector = ElementTree.parse(resources / "drawable" / resource)
        attr = "{http://schemas.android.com/apk/res/android}pathData"
        require([p.get(attr) for p in vector.iter("path")] == contours, f"Regenerate {resource}")
    check_png(ROOT / "desktop/icons/Cirrus.png", (512, 512))
    check_png(ROOT / "desktop/src/main/resources/icon.png", (1024, 1024))
    ico = (ROOT / "desktop/icons/Cirrus.ico").read_bytes()
    reserved, kind, count = struct.unpack_from("<HHH", ico)
    require((reserved, kind) == (0, 1), "Invalid ICO")
    sizes = set()
    for i in range(count):
        w, h, length, offset = struct.unpack_from("<BB6xII", ico, 6 + 16 * i)
        size = png(ico[offset:offset + length], "Windows icon")
        require(size == (w or 256, h or 256), "Invalid Windows icon size")
        sizes.add(size[0])
    require({16, 32, 48, 256} <= sizes, "Missing Windows icon size")
    icns = (ROOT / "desktop/icons/Cirrus.icns").read_bytes()
    require(struct.unpack_from(">4sI", icns) == (b"icns", len(icns)), "Invalid ICNS")
    offset = 8
    sizes = {}
    while offset < len(icns):
        label, length = struct.unpack_from(">4sI", icns, offset)
        require(length > 8, "Invalid ICNS frame")
        sizes[label] = png(icns[offset + 8:offset + length], label)
        offset += length
    require(sizes[b"ic10"] == (1024, 1024) and sizes[b"icp4"] == (16, 16), "Incomplete ICNS")


def check_text(locale, code):
    folder = LISTING / locale
    entries = {"title.txt": 30, "short_description.txt": 80, "full_description.txt": 4000,
               f"changelogs/{code}.txt": 500}
    for path, limit in entries.items():
        text = (folder / path).read_text(encoding="utf-8").strip()
        require(0 < len(text) <= limit, f"Expected 1 to {limit} characters in {folder / path}")
        if path in ("title.txt", "short_description.txt"):
            require(len(text.splitlines()) == 1, f"Expected a single line in {folder / path}")
    for path in (folder / "changelogs").glob("*.txt"):
        require(path.stem.isdigit() and int(path.stem) <= int(code), f"Check {path}")


def main():
    code = setting("app/build.gradle.kts", "versionCode")
    version = setting("app/build.gradle.kts", "versionName")
    require(version == setting("desktop/build.gradle.kts", "packageVersion"), "Different platform versions")
    for language in ("en-US", "de-DE"):
        check_text(language, code)
    images = LISTING / "en-US/images"
    check_png(images / "featureGraphic.png", (1024, 500))
    check_png(images / "icon.png", (512, 512))
    phones = sorted((images / "phoneScreenshots").glob("*.png"))
    require(3 <= len(phones) <= 8, "Expected 3 to 8 phone screens")
    seen = set()
    for i, path in enumerate(phones, 1):
        require(path.stem == str(i), f"Check screenshot order near {path}")
        data = check_png(path, (1080, 2160))
        require(data not in seen, f"Duplicate phone image {path}")
        seen.add(data)
    for name in ("chat", "providers", "music", "workspace"):
        check_png(ROOT / f"docs/screenshots/macos/{name}.png", (2400, 1760))
    check_icons()
    for doc in ("README.md", "docs/screenshots/README.md", "docs/RELEASING.md", "CONTRIBUTING.md"):
        path = ROOT / doc
        for href in re.findall(r"\]\(([^ )]+)\)", path.read_text(encoding="utf-8")):
            target = href.partition("#")[0]
            if target and "://" not in target and not target.startswith("mailto:"):
                require((path.parent / target).exists(), f"Broken relative link in {doc} to {target}")
    print(f"Cirrus {version} ({code}) listings, {len(phones)} phone screenshots, macOS gallery and native icons passed.")


if __name__ == "__main__":
    main()
