from __future__ import annotations

import os
from pathlib import Path
import subprocess
import tempfile
import unittest


REPO = Path(__file__).resolve().parent.parent
GW = REPO / "gw"


class GradleWrapperTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory(prefix="gw policy test ")
        self.root = Path(self.temp.name)
        self.bin = self.root / "bin"
        self.bin.mkdir()
        self.heavy_log = self.root / "heavy.log"
        fake_heavy = self.bin / "heavy"
        fake_heavy.write_text(
            '#!/bin/sh\nprintf "%s\\n" "$*" >> "$GW_HEAVY_LOG"\nshift\nexec "$@"\n',
            encoding="utf-8",
        )
        fake_heavy.chmod(0o755)

    def tearDown(self) -> None:
        self.temp.cleanup()

    def environment(self, *, ci: bool = False) -> dict[str, str]:
        env = {
            **os.environ,
            "GW_HEAVY_LOG": str(self.heavy_log),
            "PATH": f"{self.bin}:{os.environ['PATH']}",
        }
        if ci:
            env["CI"] = "true"
        else:
            env.pop("CI", None)
        return env

    def run_gradle_version(self, *, ci: bool = False) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            [str(GW), "--version"],
            cwd=REPO,
            env=self.environment(ci=ci),
            check=False,
            text=True,
            capture_output=True,
            timeout=120,
        )

    def test_local_invocation_routes_once_through_heavy_and_runs_gradle_wrapper(self) -> None:
        result = self.run_gradle_version()

        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("Gradle 9.8.1", result.stdout)
        heavy_calls = self.heavy_log.read_text(encoding="utf-8").splitlines()
        self.assertEqual(len(heavy_calls), 1)
        self.assertIn(f"{REPO}/gradlew --version --max-workers=2", heavy_calls[0])
        self.assertIn("-Dorg.gradle.daemon.idletimeout=600000", heavy_calls[0])

    def test_ci_invocation_runs_gradle_without_entering_heavy(self) -> None:
        result = self.run_gradle_version(ci=True)

        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("Gradle 9.8.1", result.stdout)
        self.assertFalse(self.heavy_log.exists())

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
