#!/usr/bin/env python3
"""
extract_folder.py
-----------------
Drop this script into any folder and run it. It will:

  1. Report the name of the folder the script is in.
  2. List every sub-folder inside it (nested ones too).
  3. List every text / document / code file with its name and type.
  4. Dump the raw text of each file, in order, into one output file.

Only the Python standard library is needed.
(PDF support is optional: pip install pypdf)

Usage:
    python extract_folder.py                  # scan the folder the script is in
    python extract_folder.py "C:/some/folder" # scan a different folder
    python extract_folder.py -o notes.txt     # choose the output file name
    python extract_folder.py -o -             # print to the screen instead
"""

import argparse
import codecs
import os
import re
import sys
import zipfile
import xml.etree.ElementTree as ET
from datetime import datetime
from pathlib import Path

# --------------------------------------------------------------------------
# What counts as a text / code / document file (edit these sets freely)
# --------------------------------------------------------------------------
TEXT_EXTS = {
    ".txt", ".md", ".markdown", ".rst", ".log", ".csv", ".tsv", ".json",
    ".xml", ".yaml", ".yml", ".ini", ".cfg", ".conf", ".toml", ".tex",
}
CODE_EXTS = {
    ".py", ".java", ".c", ".h", ".cpp", ".hpp", ".cc", ".cs", ".js", ".jsx",
    ".ts", ".tsx", ".html", ".htm", ".css", ".scss", ".sql", ".sh", ".bat",
    ".ps1", ".php", ".rb", ".go", ".rs", ".kt", ".swift", ".r", ".m", ".lua",
    ".pl", ".vb", ".dart", ".scala", ".xaml", ".csproj", ".sln",
}
DOC_EXTS = {".docx", ".pptx", ".odt", ".pdf"}
LEGACY_EXTS = {".doc", ".ppt"}  # old binary Office formats (listed, not readable)

# Folders that never contain anything you want to read
SKIP_DIRS = {"__pycache__", "node_modules", "venv", "bin", "obj"}

# XML namespaces used inside Office files
W = "{http://schemas.openxmlformats.org/wordprocessingml/2006/main}"
A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
P = "{http://schemas.openxmlformats.org/presentationml/2006/main}"
R = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"


def natural_key(text):
    """Sort 'Lab2' before 'Lab10'."""
    return [int(t) if t.isdigit() else t.lower() for t in re.split(r"(\d+)", str(text))]


# --------------------------------------------------------------------------
# Extractors
# --------------------------------------------------------------------------
def read_text(path):
    raw = path.read_bytes()
    if raw.startswith((codecs.BOM_UTF16_LE, codecs.BOM_UTF16_BE)):
        return raw.decode("utf-16")
    if b"\x00" in raw[:4096]:
        return "[Skipped: looks like a binary file]"
    for enc in ("utf-8-sig", "cp1252"):
        try:
            return raw.decode(enc)
        except UnicodeDecodeError:
            pass
    return raw.decode("latin-1")


def _docx_paragraph(p):
    parts = []
    for node in p.iter():
        if node.tag == W + "t":
            parts.append(node.text or "")
        elif node.tag == W + "tab":
            parts.append("\t")
        elif node.tag in (W + "br", W + "cr"):
            parts.append("\n")
    return "".join(parts)


def _docx_blocks(parent, out):
    """Walk the document body in order: paragraphs, tables, content controls."""
    for child in parent:
        if child.tag == W + "p":
            out.append(_docx_paragraph(child))
        elif child.tag == W + "tbl":
            for tr in child.findall(W + "tr"):
                cells = []
                for tc in tr.findall(W + "tc"):
                    cells.append(" ".join(_docx_paragraph(p) for p in tc.iter(W + "p")).strip())
                out.append(" | ".join(cells))
        elif child.tag == W + "sdt":
            content = child.find(W + "sdtContent")
            if content is not None:
                _docx_blocks(content, out)


def extract_docx(path):
    with zipfile.ZipFile(path) as z:
        root = ET.fromstring(z.read("word/document.xml"))
    body = root.find(W + "body")
    out = []
    _docx_blocks(body, out)
    return "\n".join(out)


def _pptx_slide_names(z):
    """Slide files in real presentation order (falls back to file-number order)."""
    try:
        pres = ET.fromstring(z.read("ppt/presentation.xml"))
        rels = ET.fromstring(z.read("ppt/_rels/presentation.xml.rels"))
        targets = {r.get("Id"): r.get("Target") for r in rels}
        names = []
        for sld in pres.iter(P + "sldId"):
            t = targets[sld.get(R + "id")]
            names.append(t.lstrip("/") if t.startswith("/") else "ppt/" + t)
        if names:
            return names
    except (KeyError, ET.ParseError):
        pass
    return sorted(
        (n for n in z.namelist() if re.fullmatch(r"ppt/slides/slide\d+\.xml", n)),
        key=natural_key,
    )


def extract_pptx(path):
    out = []
    with zipfile.ZipFile(path) as z:
        for i, name in enumerate(_pptx_slide_names(z), 1):
            root = ET.fromstring(z.read(name))
            paras = []
            for p in root.iter(A + "p"):
                text = "".join(t.text or "" for t in p.iter(A + "t"))
                if text.strip():
                    paras.append(text)
            out.append(f"--- Slide {i} ---\n" + "\n".join(paras))
    return "\n\n".join(out)


def extract_odt(path):
    with zipfile.ZipFile(path) as z:
        root = ET.fromstring(z.read("content.xml"))
    lines = []
    for el in root.iter():
        if el.tag.rsplit("}", 1)[-1] in ("p", "h"):
            lines.append("".join(el.itertext()))
    return "\n".join(lines)


def extract_pdf(path):
    try:
        from pypdf import PdfReader
    except ImportError:
        try:
            from PyPDF2 import PdfReader
        except ImportError:
            return "[PDF skipped: run  pip install pypdf  to enable PDF text extraction]"
    reader = PdfReader(str(path))
    pages = [f"--- Page {i} ---\n{(pg.extract_text() or '').strip()}"
             for i, pg in enumerate(reader.pages, 1)]
    return "\n\n".join(pages)


EXTRACTORS = {
    ".docx": extract_docx,
    ".pptx": extract_pptx,
    ".odt": extract_odt,
    ".pdf": extract_pdf,
}


def classify(path):
    ext = path.suffix.lower()
    if ext in DOC_EXTS or ext in LEGACY_EXTS:
        return "document"
    if ext in CODE_EXTS:
        return "code"
    if ext in TEXT_EXTS:
        return "text"
    return None


def extract(path):
    ext = path.suffix.lower()
    if ext in LEGACY_EXTS:
        return f"[Skipped: legacy {ext} format. Re-save as {ext}x to extract it]"
    return EXTRACTORS.get(ext, read_text)(path)


# --------------------------------------------------------------------------
# Scanning + report
# --------------------------------------------------------------------------
def human_size(n):
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024 or unit == "GB":
            return f"{n:.0f} {unit}" if unit == "B" else f"{n:.1f} {unit}"
        n /= 1024


def scan(root, skip_paths):
    """Return (sub-folders, files) in reading order: top folder first, then each sub-folder."""
    folders, files = [], []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = sorted(
            (d for d in dirnames if not d.startswith(".") and d not in SKIP_DIRS),
            key=natural_key,
        )
        rel_dir = Path(dirpath).relative_to(root)
        if rel_dir != Path("."):
            folders.append(rel_dir)
        for fn in sorted(filenames, key=natural_key):
            full = Path(dirpath) / fn
            if fn.startswith(("~$", ".")) or full.resolve() in skip_paths:
                continue
            kind = classify(full)
            if kind:
                files.append((full, kind))
    return folders, files


def build_report(root, folders, files):
    bar = "=" * 70
    thin = "-" * 70
    lines = [
        bar,
        f"CURRENT FOLDER : {root.name or root}",
        f"FULL PATH      : {root}",
        f"EXTRACTED ON   : {datetime.now():%Y-%m-%d %H:%M:%S}",
        bar,
        "",
        f"SUB-FOLDERS ({len(folders)})",
        thin,
    ]
    if folders:
        for f in folders:
            lines.append("  " * (len(f.parts) - 1) + f"{f.name}/")
    else:
        lines.append("(none)")

    lines += ["", f"FILES ({len(files)})  in extraction order", thin]
    for i, (path, kind) in enumerate(files, 1):
        rel = path.relative_to(root).as_posix()
        lines.append(f"{i:>3}. [{kind:<8}] {rel}   ({path.suffix.lower() or 'no ext'})")

    lines += ["", bar, "RAW CONTENTS", bar]
    errors = 0
    for i, (path, kind) in enumerate(files, 1):
        rel = path.relative_to(root).as_posix()
        try:
            content = extract(path)
        except Exception as exc:  # one bad file should not stop the run
            content = f"[ERROR reading file: {exc}]"
            errors += 1
        lines += [
            "",
            thin,
            f"[{i}] {rel}",
            f"    folder: {path.parent.name}  |  type: {kind} ({path.suffix.lower() or 'no ext'})"
            f"  |  size: {human_size(path.stat().st_size)}",
            thin,
            content.rstrip(),
        ]

    lines += ["", bar, f"DONE: {len(files)} files, {len(folders)} sub-folders, {errors} errors", bar]
    return "\n".join(lines) + "\n"


def script_folder():
    try:
        return Path(__file__).resolve().parent
    except NameError:  # e.g. pasted into an interactive shell
        return Path.cwd()


def main():
    ap = argparse.ArgumentParser(description="Extract folder structure and raw text from text/doc/code files.")
    ap.add_argument("folder", nargs="?", help="folder to scan (default: the folder this script is in)")
    ap.add_argument("-o", "--output", help="output file (default: extracted_contents.txt in the folder); use - for screen")
    args = ap.parse_args()

    root = Path(args.folder).resolve() if args.folder else script_folder()
    if not root.is_dir():
        sys.exit(f"Not a folder: {root}")

    to_screen = args.output == "-"
    out_path = None if to_screen else Path(args.output or root / "extracted_contents.txt").resolve()

    skip = set()
    if out_path:
        skip.add(out_path)
    try:
        skip.add(Path(__file__).resolve())
    except NameError:
        pass

    folders, files = scan(root, skip)
    report = build_report(root, folders, files)

    if to_screen:
        if hasattr(sys.stdout, "reconfigure"):
            sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        print(report)
    else:
        out_path.write_text(report, encoding="utf-8")
        print(f"Folder: {root.name}")
        print(f"Found {len(folders)} sub-folders and {len(files)} files.")
        print(f"Saved to: {out_path}")


if __name__ == "__main__":
    main()
