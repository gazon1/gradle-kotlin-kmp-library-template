from __future__ import annotations

import os
from pathlib import Path
import subprocess
import tempfile
import unittest


REPO = Path(__file__).parent.parent


class GradleWrapperPolicyTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory(prefix="gw policy test ")
        self.root = Path(self.temp.name)
        (self.root / "scripts").mkdir()
        test_gw = self.root / "gw"
        test_gw.write_bytes((REPO / "gw").read_bytes())
        test_gw.chmod(0o755)
        gradlew = self.root / "gradlew"
        gradlew.write_text(
            '#!/bin/sh\nprintf "gradle:%s\\n" "$*"\n[ "$1" != fail ] || exit 37\n',
            encoding="utf-8",
        )
        gradlew.chmod(0o755)
        self.bin = self.root / "bin"
        self.bin.mkdir()
        self.heavy = self.bin / "heavy"
        self.heavy.write_text(
            '#!/bin/sh\nprintf "heavy\\n" >> "$GW_LOG"\nshift\nexec "$@"\n',
            encoding="utf-8",
        )
        self.heavy.chmod(0o755)

    def tearDown(self) -> None:
        self.temp.cleanup()

    def environment(self, *, ci: bool = False) -> dict[str, str]:
        env = {
            **os.environ,
            "PATH": f"{self.bin}:{os.environ['PATH']}",
            "GRADLE_USER_HOME": str(self.root / "explicit gradle home"),
            "GW_LOG": str(self.root / "heavy.log"),
        }
        if ci:
            env["CI"] = "true"
        else:
            env.pop("CI", None)
        return env

    def test_local_build_acquires_one_heavy_slot_and_applies_local_limits(self) -> None:
        result = subprocess.run([str(self.root / "gw"), "help"], env=self.environment(), text=True, capture_output=True)

        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual((self.root / "heavy.log").read_text(encoding="utf-8").splitlines(), ["heavy"])
        self.assertIn("gradle:help --max-workers=2 -Dorg.gradle.daemon.idletimeout=600000", result.stdout)
        self.assertFalse((self.root / "explicit gradle home").exists())

    def test_local_wrapper_preserves_gradle_exit_status(self) -> None:
        result = subprocess.run([str(self.root / "gw"), "fail"], env=self.environment(), text=True, capture_output=True)

        self.assertEqual(result.returncode, 37)

    def test_ci_build_skips_heavy_and_uses_the_explicit_home(self) -> None:
        result = subprocess.run([str(self.root / "gw"), "help"], env=self.environment(ci=True), text=True, capture_output=True)

        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse((self.root / "heavy.log").exists())
        self.assertEqual(result.stdout.strip(), "gradle:help")

    def test_repository_owned_local_entry_points_do_not_bypass_gw(self) -> None:
        audited = [
            *REPO.joinpath(".just").rglob("*.just"),
            REPO / "justfile",
            REPO / "CONTRIBUTING.md",
            REPO / "docs/decisions/0002-dependency-version-ownership.md",
            REPO / "scripts/verify-consumer.mjs",
        ]
        bypasses = [str(path.relative_to(REPO)) for path in audited if "./gradlew" in path.read_text()]

        self.assertEqual(bypasses, [])
        self.assertFalse((REPO / "verification/run-apksim.sh").exists())


if __name__ == "__main__":
    unittest.main()
