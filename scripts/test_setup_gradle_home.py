from __future__ import annotations

import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).parent))
from setup_gradle_home import prepare


SCRIPT = Path(__file__).with_name("setup_gradle_home.py")
REPO = SCRIPT.parent.parent


class GradleHomeSetupTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory(prefix="gradle home test ")
        self.root = Path(self.temp.name)
        self.private = self.root / "worktree home"
        self.shared = self.root / "shared gradle home"
        self.version = "9.8.1"

    def tearDown(self) -> None:
        self.temp.cleanup()

    def test_initialization_is_idempotent_and_keeps_configuration_cache_private(self) -> None:
        (self.shared / "wrapper/dists").mkdir(parents=True)
        shared_version = self.shared / "caches" / self.version
        (shared_version / "modules-2").mkdir(parents=True)
        (shared_version / "cc-keystore").mkdir()
        private_keystore = self.private / "caches" / self.version / "cc-keystore"
        private_keystore.mkdir(parents=True)
        (private_keystore / "private-key").write_text("local", encoding="utf-8")

        prepare(REPO, self.private, self.shared)
        prepare(REPO, self.private, self.shared)

        self.assertTrue((self.private / "wrapper/dists").is_symlink())
        self.assertEqual(
            (self.private / "caches" / self.version / "modules-2").resolve(),
            (shared_version / "modules-2").resolve(),
        )
        self.assertFalse((self.private / "caches" / self.version / "cc-keystore").is_symlink())
        self.assertEqual((private_keystore / "private-key").read_text(encoding="utf-8"), "local")

    def test_missing_shared_home_and_gradle_version_cache_are_safe(self) -> None:
        prepare(REPO, self.private, self.shared)

        self.assertTrue(self.private.is_dir())
        self.assertFalse((self.private / "wrapper/dists").exists())
        self.assertFalse((self.private / "caches" / self.version).exists())

    def test_existing_directories_and_foreign_links_are_preserved(self) -> None:
        (self.private / "wrapper/dists").mkdir(parents=True)
        (self.private / "custom").mkdir()
        (self.private / "custom/file").write_text("keep", encoding="utf-8")
        foreign = self.root / "elsewhere"
        (self.private / "foreign").symlink_to(foreign, target_is_directory=True)
        self.shared.mkdir(parents=True)

        prepare(REPO, self.private, self.shared)

        self.assertFalse((self.private / "wrapper/dists").is_symlink())
        self.assertEqual((self.private / "custom/file").read_text(encoding="utf-8"), "keep")
        self.assertTrue((self.private / "foreign").is_symlink())
        self.assertEqual(os.readlink(self.private / "foreign"), str(foreign))

    def test_shared_cache_links_are_created_safely_in_parallel(self) -> None:
        shared_dists = self.shared / "wrapper/dists"
        shared_dists.mkdir(parents=True)
        (shared_dists / "distribution.marker").write_text("ready", encoding="utf-8")
        shared_cache = self.shared / "caches" / self.version / "files-2.1"
        shared_cache.mkdir(parents=True)
        (shared_cache / "artifact.marker").write_text("ready", encoding="utf-8")
        worktrees = []
        for index in range(2):
            worktree = self.root / f"worktree {index}"
            (worktree / "gradle/wrapper").mkdir(parents=True)
            (worktree / "gradle/wrapper/gradle-wrapper.properties").write_text(
                f"distributionUrl=https\\://services.gradle.org/distributions/gradle-{self.version}-bin.zip\n",
                encoding="utf-8",
            )
            worktrees.append(worktree)
        workers = [
            subprocess.Popen([
                sys.executable,
                str(SCRIPT),
                "--repo",
                str(worktree),
                "--private",
                str(self.root / f"private {index}"),
                "--shared",
                str(self.shared),
            ])
            for index, worktree in enumerate(worktrees)
        ]
        self.assertEqual([worker.wait(timeout=10) for worker in workers], [0, 0])
        for index in range(2):
            private = self.root / f"private {index}"
            self.assertEqual(
                (private / "wrapper/dists/distribution.marker").read_text(encoding="utf-8"),
                "ready",
            )
            self.assertEqual(
                (private / "caches" / self.version / "files-2.1/artifact.marker").read_text(
                    encoding="utf-8"
                ),
                "ready",
            )
            self.assertFalse((private / "caches" / self.version / "cc-keystore").is_symlink())

    def test_explicit_gradle_user_home_is_not_modified(self) -> None:
        explicit = self.root / "explicit home"
        explicit.mkdir()
        env = {
            **os.environ,
            "GRADLE_USER_HOME": str(explicit),
            "GRADLE_SHARED_USER_HOME": str(self.shared),
        }

        subprocess.run([sys.executable, str(SCRIPT)], env=env, check=True)

        self.assertEqual(list(explicit.iterdir()), [])
        self.assertFalse(self.shared.exists())


if __name__ == "__main__":
    unittest.main()
