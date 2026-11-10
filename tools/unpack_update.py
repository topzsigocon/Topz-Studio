#!/usr/bin/env python3
"""Safely apply an update ZIP to the repository working tree.

Usage: unpack_update.py <update.zip> <repo_root>

Rules
  * Every entry is validated first; nothing is written if any entry is unsafe.
  * Path traversal (.., absolute paths, drive letters, backslashes, NUL), symlinks
    and oversized archives are rejected.
  * A single wrapper folder (e.g. TopzStudio/) is stripped, but a folder that is
    itself a project root (app/, core/, docs/ ...) is never stripped.
  * Files are only added or replaced. Nothing is deleted unless the ZIP carries a
    `_delete.txt` manifest (one repo-relative file path per line); only those exact
    files are removed, directories and wildcards are refused.
  * .git/, .github/, updates/ and keystore/ (the signing key) are protected (GITHUB_TOKEN cannot push workflow
    changes); such entries are skipped with a warning.
  * XML / JSON / Kotlin / Gradle files are sanity-checked, and the resulting tree
    must still contain the required project files.
"""
import json
import os
import posixpath
import shutil
import stat
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

KNOWN_ROOTS = {"app", "core", "docs", "gradle", "tools", "updates", ".github"}
PROTECTED = (".git/", ".github/", "updates/", "keystore/")
REQUIRED = ["settings.gradle.kts", "build.gradle.kts", "app/build.gradle.kts",
            "core/build.gradle.kts", "app/src/main/AndroidManifest.xml", "gradlew"]
MAX_TOTAL = 500 * 1024 * 1024
MAX_FILE = 100 * 1024 * 1024
MAX_FILES = 5000
DELETE_MANIFEST = "_delete.txt"
IGNORED = ("__MACOSX/",)
IGNORED_NAMES = (".DS_Store", "Thumbs.db")

errors, warnings = [], []


def fail(msg):
    errors.append(msg)


def clean(name):
    """Return a safe repo-relative POSIX path or None (and record an error)."""
    if "\x00" in name or "\\" in name:
        fail(f"Unsafe path (NUL or backslash): {name!r}")
        return None
    if name.startswith("/") or (len(name) > 1 and name[1] == ":"):
        fail(f"Absolute path not allowed: {name}")
        return None
    norm = posixpath.normpath(name)
    if norm == ".." or norm.startswith("../") or "/../" in norm or norm == ".":
        fail(f"Path traversal not allowed: {name}")
        return None
    return norm


def main():
    if len(sys.argv) != 3:
        print("usage: unpack_update.py <update.zip> <repo_root>")
        return 2
    zpath, root = sys.argv[1], os.path.realpath(sys.argv[2])
    if not zipfile.is_zipfile(zpath):
        print(f"::error::{zpath} is not a valid ZIP file")
        return 1

    with zipfile.ZipFile(zpath) as z:
        bad = z.testzip()
        if bad:
            print(f"::error::Corrupt ZIP entry: {bad}")
            return 1
        infos = [i for i in z.infolist()
                 if not i.filename.startswith(IGNORED)
                 and posixpath.basename(i.filename.rstrip("/")) not in IGNORED_NAMES]
        files = [i for i in infos if not i.is_dir()]
        if not files:
            print("::error::The ZIP contains no files")
            return 1
        if len(files) > MAX_FILES:
            print(f"::error::Too many files in ZIP ({len(files)} > {MAX_FILES})")
            return 1
        if sum(i.file_size for i in files) > MAX_TOTAL or any(i.file_size > MAX_FILE for i in files):
            print("::error::ZIP is too large when extracted")
            return 1

        # Strip one wrapper folder when it is not a project root.
        tops = {i.filename.split("/", 1)[0] for i in files}
        strip = ""
        if len(tops) == 1 and all("/" in i.filename for i in files):
            top = next(iter(tops))
            if top not in KNOWN_ROOTS:
                strip = top + "/"

        plan, deletes = {}, []
        for info in files:
            mode = info.external_attr >> 16
            if mode and stat.S_ISLNK(mode):
                fail(f"Symlinks are not allowed: {info.filename}")
                continue
            name = info.filename[len(strip):] if strip and info.filename.startswith(strip) else info.filename
            rel = clean(name)
            if rel is None:
                continue
            if rel == DELETE_MANIFEST:
                for ln in z.read(info).decode("utf-8", "replace").splitlines():
                    ln = ln.strip()
                    if not ln or ln.startswith("#"):
                        continue
                    d = clean(ln)
                    if d is None:
                        continue
                    if any(ch in d for ch in "*?[") or d.endswith("/"):
                        fail(f"_delete.txt: only exact file paths allowed: {ln}")
                    elif d.startswith(PROTECTED):
                        warnings.append(f"Delete skipped (protected path): {d}")
                    else:
                        deletes.append(d)
                continue
            if (rel + "/").startswith(PROTECTED) or rel.startswith(PROTECTED):
                warnings.append(f"Skipped protected path: {rel}")
                continue
            if rel in plan:
                fail(f"Duplicate entry in ZIP: {rel}")
                continue
            plan[rel] = info

        # Content sanity checks (before touching the repo).
        for rel, info in plan.items():
            data = z.read(info)
            ext = rel.rsplit(".", 1)[-1].lower() if "." in rel else ""
            try:
                if ext in ("kt", "kts", "xml", "json", "md", "yml", "yaml", "txt", "properties", "py"):
                    data.decode("utf-8")
                    if b"\x00" in data:
                        fail(f"Binary data in text file: {rel}")
                if ext == "xml":
                    ET.fromstring(data)
                elif ext == "json":
                    json.loads(data)
                elif ext in ("kt", "kts") and not data.strip():
                    fail(f"Empty source file: {rel}")
            except Exception as exc:  # noqa: BLE001 - report any parser problem
                fail(f"Invalid content in {rel}: {exc}")

        # The resulting tree must stay a valid project.
        removed = set(deletes)
        for req in REQUIRED:
            if (req in removed) or not (req in plan or os.path.exists(os.path.join(root, req))):
                fail(f"Required project file would be missing after update: {req}")
        if not plan and not deletes:
            fail("Nothing to apply: every entry was skipped")

        if errors:
            for e in errors:
                print(f"::error::{e}")
            print("Update rejected; no files were changed.")
            return 1

        # Apply: stage to a temp dir inside the repo's filesystem, then move into place.
        written, replaced = [], []
        stage = tempfile.mkdtemp(prefix="unpack-", dir=root)
        try:
            for rel, info in plan.items():
                dest = os.path.realpath(os.path.join(root, rel))
                if not dest.startswith(root + os.sep):
                    print(f"::error::Resolved path escapes the repo: {rel}")
                    return 1
                tmp = os.path.join(stage, str(len(written) + len(replaced)))
                with z.open(info) as src, open(tmp, "wb") as out:
                    shutil.copyfileobj(src, out)
                os.makedirs(os.path.dirname(dest), exist_ok=True)
                (replaced if os.path.exists(dest) else written).append(rel)
                os.replace(tmp, dest)
                if rel == "gradlew" or rel.endswith(".sh"):
                    os.chmod(dest, 0o755)
        finally:
            shutil.rmtree(stage, ignore_errors=True)

        removed_ok = []
        for d in deletes:
            p = os.path.realpath(os.path.join(root, d))
            if not p.startswith(root + os.sep):
                continue
            if os.path.isfile(p):
                os.remove(p)
                removed_ok.append(d)
            else:
                warnings.append(f"Delete skipped (file not found): {d}")

    for w in warnings:
        print(f"::warning::{w}")
    lines = [f"### Update applied", f"- added: {len(written)}", f"- replaced: {len(replaced)}",
             f"- deleted: {len(removed_ok)}", f"- skipped/warnings: {len(warnings)}"]
    print("\n".join(lines))
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as fh:
            fh.write("\n".join(lines) + "\n")
            for w in warnings:
                fh.write(f"- ⚠️ {w}\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
