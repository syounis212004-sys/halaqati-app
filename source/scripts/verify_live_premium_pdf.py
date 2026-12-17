"""Read back the API 35 synthetic attendance PDF independently of WebView."""
import hashlib
from pathlib import Path
import re
import subprocess
import sys


def verify(directory: Path) -> None:
    pdf = directory / "premium-v2-device.pdf"
    info = subprocess.check_output(["pdfinfo", pdf], text=True)
    (directory / "pdfinfo.txt").write_text(info)
    fonts = subprocess.check_output(["pdffonts", pdf], text=True)
    (directory / "pdffonts.txt").write_text(fonts)
    count = int(re.search(r"^Pages:\s+(\d+)", info, re.M)[1])
    text = subprocess.check_output(["pdftotext", "-layout", pdf, "-"], encoding="utf-8")
    pages = text.removesuffix("\f").split("\f")
    if count < 2 or count != len(pages) or any(not page.strip() for page in pages):
        raise ValueError("Blank or missing PDF page")
    # ASCII-only detail cells avoid depending on Arabic shaping or bidi extraction.
    expected = [f"ROW{i:04d}" for i in range(1, 46)]
    if sorted(re.findall(r"ROW[0-9]+", text)) != expected:
        raise ValueError("Missing or duplicate PDF detail cells")
    digest = hashlib.sha256(pdf.read_bytes()).hexdigest()
    summary = f"Android synthetic PDF • {count} pages • {len(expected)} rows • SHA-256 {digest}"
    print(summary)
    (directory / "verified.txt").write_text(summary + "\n")


if __name__ == "__main__":
    verify(Path(sys.argv[1]))
