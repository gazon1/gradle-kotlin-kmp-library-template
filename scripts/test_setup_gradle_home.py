import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from scripts.setup_gradle_home import SHARED_VERSION_CACHE_ENTRIES, prepare


class GradleHomeSetupTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.root = Path(self.temporary.name)
        self.repo = self.root / "repo"
        self.repo.mkdir()
        (self.repo / "gradle/wrapper").mkdir(parents=True)
        (self.repo / "gradle/wrapper/gradle-wrapper.properties").write_text(
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.8.1-bin.zip\n",
            encoding="utf-8",
        )
        self.shared = self.root / "shared"

    def tearDown(self):
        self.temporary.cleanup()

    def test_cold_start_creates_shared_targets_and_two_worktrees_link_them(self):
        first = self.root / "first/.gradle-user-home"
        second = self.root / "second/.gradle-user-home"
        self.assertFalse(self.shared.exists())

        prepare(self.repo, first, self.shared)
        prepare(self.repo, second, self.shared)

        for relative in ("wrapper/dists", "caches/modules-2", "jdks"):
            self.assertTrue((first / relative).is_symlink())
            self.assertEqual((first / relative).resolve(), (second / relative).resolve())
        for name in SHARED_VERSION_CACHE_ENTRIES:
            first_entry = first / "caches/9.8.1" / name
            second_entry = second / "caches/9.8.1" / name
            self.assertTrue(first_entry.is_symlink(), name)
            self.assertEqual(first_entry.resolve(), second_entry.resolve(), name)
        for name in ("kotlin-dsl", "groovy-dsl"):
            self.assertFalse((first / "caches/9.8.1" / name).is_symlink(), name)
        self.assertFalse((first / "caches/9.8.1/cc-keystore").exists())

    def test_repeated_initialization_preserves_existing_private_data(self):
        private = self.root / "worktree/.gradle-user-home"
        private_cache = private / "caches/9.8.1"
        (private_cache / "cc-keystore").mkdir(parents=True)
        marker = private_cache / "cc-keystore/secret"
        marker.write_text("private", encoding="utf-8")

        prepare(self.repo, private, self.shared)
        prepare(self.repo, private, self.shared)

        self.assertTrue(marker.is_file())
        self.assertFalse((private_cache / "cc-keystore").is_symlink())
        self.assertTrue((private_cache / "dependencies-accessors").is_symlink())

    def test_existing_directories_and_foreign_symlinks_are_preserved(self):
        private = self.root / "worktree/.gradle-user-home"
        (private / "caches/modules-2").mkdir(parents=True)
        foreign = self.root / "foreign-cache"
        foreign.mkdir()
        (private / "wrapper").mkdir(parents=True)
        (private / "wrapper/dists").symlink_to(foreign, target_is_directory=True)
        dangling = private / "caches/jars-9"
        dangling.parent.mkdir(parents=True, exist_ok=True)
        dangling.symlink_to(self.root / "missing-cache")

        prepare(self.repo, private, self.shared)

        self.assertTrue((private / "caches/modules-2").is_dir())
        self.assertFalse((private / "caches/modules-2").is_symlink())
        self.assertEqual((private / "wrapper/dists").readlink(), foreign)
        self.assertTrue(dangling.is_symlink())
        self.assertFalse(dangling.exists())

    def test_paths_with_spaces_are_supported(self):
        repo = self.root / "repository with spaces"
        (repo / "gradle/wrapper").mkdir(parents=True)
        (repo / "gradle/wrapper/gradle-wrapper.properties").write_text(
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.8.1-bin.zip\n",
            encoding="utf-8",
        )
        private = self.root / "worktree home/.gradle-user-home"
        shared = self.root / "shared gradle home"

        prepare(repo, private, shared)

        self.assertEqual((private / "wrapper/dists").resolve(), (shared / "wrapper/dists").resolve())

    def test_concurrent_worktree_initialization_is_serialized_and_complete(self):
        setup_script = Path(__file__).with_name("setup_gradle_home.py")
        first = self.root / "first/.gradle-user-home"
        second = self.root / "second/.gradle-user-home"
        shared = self.root / "cold shared home"
        commands = (
            [sys.executable, str(setup_script), "--repo", str(self.repo), "--private", str(first), "--shared", str(shared)],
            [sys.executable, str(setup_script), "--repo", str(self.repo), "--private", str(second), "--shared", str(shared)],
        )

        processes = [subprocess.Popen(command) for command in commands]
        results = [process.wait(timeout=15) for process in processes]

        self.assertEqual(results, [0, 0])
        for private in (first, second):
            for relative in ("wrapper/dists", "caches/modules-2", "jdks"):
                self.assertTrue((private / relative).is_symlink(), relative)
                self.assertEqual((private / relative).resolve(), (shared / relative).resolve(), relative)

    def test_explicit_gradle_user_home_is_not_changed(self):
        private = self.root / "user-home"
        private.mkdir()
        sentinel = private / "sentinel"
        sentinel.write_text("owned by caller", encoding="utf-8")
        environment = {**os.environ, "GRADLE_USER_HOME": str(private)}

        result = subprocess.run(
            [sys.executable, str(Path(__file__).with_name("setup_gradle_home.py")), "--repo", str(self.repo)],
            env=environment,
            check=False,
        )

        self.assertEqual(result.returncode, 0)
        self.assertEqual(list(private.iterdir()), [sentinel])
        self.assertFalse(self.shared.exists())


if __name__ == "__main__":
    unittest.main()
