#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""zip, the way git bash does not have it: python3 scripts-15pro/zip.py <archive> <paths...>

The paths are relative to the current directory, which is what the build script wants
(it runs this inside the directory whose files go into the archive).
"""
import os
import sys
import zipfile


def main(argv):
    if len(argv) < 3:
        sys.stderr.write("usage: zip.py <archive> <paths...>\n")
        return 2
    archive, paths = argv[1], argv[2:]
    with zipfile.ZipFile(archive, "a", zipfile.ZIP_DEFLATED) as z:
        for p in paths:
            if os.path.isdir(p):
                # the archive's names keep the path as given: "assets/gpu/..." stays
                # "assets/gpu/...", which is where the app looks for it
                for root, _, files in os.walk(p):
                    for f in files:
                        full = os.path.join(root, f)
                        z.write(full, full)
            elif os.path.exists(p):
                z.write(p, p)
            else:
                sys.stderr.write("zip.py: no such file: %s\n" % p)
                return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
