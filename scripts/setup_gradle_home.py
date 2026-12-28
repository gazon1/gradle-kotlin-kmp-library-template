#!/usr/bin/env python3
"""Prepare a worktree-private Gradle User Home with selected shared caches."""

from __future__ import annotations

import argparse
import fcntl
import os
from pathlib import Path
import sys


SHARED_ENTRIES = (
    "wrapper/dists",
    "caches/modules-2",
    "caches/jars-9",
    "caches/transforms-4",
    "caches/transforms-5",
    "caches/build-cache-1",
    "jdks",
)
SHARED_VERSION_CACHE_ENTRIES = (
    "dependencies-accessors",
    "expanded",
    "file-changes",
    "fileContent",
    "fileHashes",
    "generated-gradle-jars",
    "javaCompile",
    "jvms",
    "md-rule",
    "md-supplier",
    "transforms",
    "workerMain",
)


def gradle_version(repo: Path) -> str:
    wrapper = repo / "gradle/wrapper/gradle-wrapper.properties"
    for line in wrapper.read_text(encoding="utf-8").splitlines():
        if line.startswith("distributionUrl="):
            filename = line.rsplit("/", 1)[1]
            version = filename.removeprefix("gradle-").removesuffix("-bin.zip")
            return version.removesuffix("-all.zip")
    raise RuntimeError(f"No distributionUrl found in {wrapper}")


def link_directory(private: Path, shared: Path) -> None:
    shared.mkdir(parents=True, exist_ok=True)
    private.parent.mkdir(parents=True, exist_ok=True)
    if private.resolve(strict=False) == shared.resolve():
        return
    if private.is_symlink():
        return  # A foreign or dangling link is user data; leave it alone.
    if private.exists():
        return  # Preserve real directories and files already in the private home.
    private.symlink_to(shared, target_is_directory=True)


def prepare(repo: Path, private: Path, shared: Path) -> None:
    private.mkdir(parents=True, exist_ok=True)
    shared.mkdir(parents=True, exist_ok=True)
    lock_path = shared / ".kmp-template-gradle-home.lock"
    with lock_path.open("a", encoding="utf-8") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        for relative in SHARED_ENTRIES:
            link_directory(private / relative, shared / relative)

        version = gradle_version(repo)
        shared_version = shared / "caches" / version
        private_version = private / "caches" / version
        shared_version.mkdir(parents=True, exist_ok=True)
        if private_version.is_symlink() or (private_version.exists() and not private_version.is_dir()):
            return
        private_version.mkdir(parents=True, exist_ok=True)
        for name in SHARED_VERSION_CACHE_ENTRIES:
            link_directory(private_version / name, shared_version / name)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--private", type=Path)
    parser.add_argument("--shared", type=Path)
    arguments = parser.parse_args()
    repo = arguments.repo.resolve()
    private = Path(os.environ.get("GRADLE_USER_HOME", repo / ".gradle-user-home")).expanduser()
    if "GRADLE_USER_HOME" in os.environ and arguments.private is None:
        return 0  # Explicit homes, including CI homes, belong entirely to the caller.
    if arguments.private is not None:
        private = arguments.private.expanduser()
    shared_home = arguments.shared or Path(
        os.environ.get("GRADLE_SHARED_USER_HOME", Path.home() / ".gradle")
    )
    shared = shared_home.expanduser()
    try:
        prepare(repo, private, shared)
    except (OSError, RuntimeError) as error:
        print(f"Gradle User Home setup failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
