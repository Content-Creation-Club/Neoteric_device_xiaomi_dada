#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Stage the sun loaders' versioned GKI and flat vendor module layouts."""
import argparse
import os
from pathlib import Path
from shutil import copyfile, copytree
from subprocess import check_output, run
from tempfile import TemporaryDirectory


HERE = Path(__file__).parent


def write_list(path, entries):
    path.write_text("".join(f"{entry}\n" for entry in entries))


def flat_metadata(source, dest, prefix):
    # The vendor loaders expect absolute paths, even for the flattened GKI view.
    lines = (source / "modules.dep").read_text().splitlines()
    write_list(dest / "modules.dep", (
        " ".join(prefix + Path(word).name for word in line.split()) for line in lines
    ))
    copyfile(source / "modules.alias", dest / "modules.alias")
    if prefix != "/system/lib/modules/":
        copyfile(source / "modules.softdep", dest / "modules.softdep")


def ramdisk(args, root):
    stage = root.parent / "depmod"
    version = stage / "lib/modules/0.0"
    dest = version / "lib/modules"
    dest.mkdir(parents=True)
    for module in args.modules:
        copyfile(module, dest / module.name)
    run([args.depmod, "-b", stage, "0.0"], check=True)
    flat_metadata(version, dest, "/lib/modules/")
    # UFS needs TME before the vendor partitions are mounted.
    deps = (dest / "modules.dep").read_text().splitlines()
    if not any(line.startswith("/lib/modules/qcom_ice.ko:") and
               "/lib/modules/tmecom-intf.ko" in line.split() for line in deps):
        raise ValueError("Missing first-stage qcom_ice -> tmecom-intf dependency")
    copyfile(args.blocklist, dest / "modules.blocklist")
    copyfile(HERE / "modules.load.platform", dest / "modules.load")
    copyfile(HERE / "modules.load.recovery", dest / "modules.load.recovery")
    (root / "first_stage_ramdisk").mkdir(parents=True)
    copyfile(args.fstab, root / "first_stage_ramdisk/fstab.qcom")
    (version / "lib").rename(root / "lib")
    archive = check_output([args.mkbootfs, root])
    with args.output.open("wb") as out:
        run([args.lz4, "-q", "-l", "-12", "--favor-decSpeed", "-c"],
            input=archive, stdout=out, check=True)


def dlkm(args, root):
    system = args.part == "system_dlkm"
    # system_dlkm_modprobe.sh selects the running kernel release. The vendor
    # loader instead searches only /vendor_dlkm/lib/modules, after GKI modules.
    official = args.release.name == "gki-info.txt"
    if official:
        release = next(line.split("=", 1)[1] for line in args.release.read_text().splitlines()
                       if line.startswith("kernel_release="))
    else:
        release = args.release.read_text().strip()
    stage = root if system else root.parent / "depmod"
    version = stage / "lib/modules" / release
    flat = root / ("flatten/lib/modules" if system else "lib/modules")
    flat.mkdir(parents=True)
    order = (HERE / f"modules.load.{args.part}").read_text().splitlines()
    if [Path(entry).name for entry in order] != [m.name for m in args.modules]:
        raise ValueError(f"Module sources do not match {args.part} load order")
    for entry, module in zip(order, args.modules):
        target = version / entry
        target.parent.mkdir(parents=True, exist_ok=True)
        copyfile(module, target)
        os.link(target, flat / module.name)
    write_list(version / "modules.order", order)
    if not official:
        core = args.release.parents[2]
        for name in ("modules.builtin", "modules.builtin.modinfo"):
            copyfile(core / name, version / name)
    run([args.depmod, "-b", stage, release], check=True)
    write_list(flat / "modules.load", (m.name for m in args.modules))
    if system:
        write_list(version / "modules.load", order)
        flat_metadata(version, flat, "/system/lib/modules/")
    else:
        copyfile(args.blocklist, flat / "modules.blocklist")
        flat_metadata(version, flat, "/vendor/lib/modules/")

    copytree(args.etc, root / "etc", copy_function=copyfile)
    for path in root.rglob("*"):
        path.chmod(0o755 if path.is_dir() else 0o644)
    run([args.mkfs, "--quiet", "--all-root", "-T1230768000", "-b4096",
         "-zlz4hc,level=12", "-C4096", "--mount-point", args.part,
         "--file-contexts", HERE / "file_contexts", args.output, root], check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("part", choices=("ramdisk", "system_dlkm", "vendor_dlkm"))
    parser.add_argument("output", type=Path)
    parser.add_argument("depmod", type=Path)
    parser.add_argument("--modules", nargs="+", type=Path, required=True)
    for name in ("release", "etc", "blocklist", "fstab", "mkbootfs", "lz4", "mkfs"):
        parser.add_argument("--" + name, type=Path)
    args = parser.parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=args.output.parent) as tmp:
        root = Path(tmp) / args.part
        if args.part == "ramdisk":
            ramdisk(args, root)
        else:
            dlkm(args, root)


if __name__ == "__main__":
    main()
