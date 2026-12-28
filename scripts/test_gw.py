from pathlib import Path
import os
import re
import shutil
import subprocess
import tempfile
import unittest


MISE = shutil.which("mise")


class GradleLauncherTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.root = Path(self.temporary.name) / "repo with spaces"
        self.root.mkdir()
        (self.root / "scripts").mkdir()
        shutil.copy2(Path(__file__).resolve().parents[1] / "gw", self.root / "gw")
        (self.root / "scripts/setup_gradle_home.py").write_text("pass\n", encoding="utf-8")
        self.log = self.root / "arguments"
        self.cwd_log = self.root / "gradle-cwd"
        (self.root / "gradlew").write_text(
            "#!/bin/sh\nprintf '%s\\n' \"$@\" >\"$GW_TEST_LOG\"\npwd >\"$GW_TEST_CWD_LOG\"\nexit \"${GW_TEST_EXIT:-0}\"\n",
            encoding="utf-8",
        )
        (self.root / "gradlew").chmod(0o700)
        bindir = self.root / "bin"
        bindir.mkdir()
        heavy = bindir / "heavy"
        heavy.write_text(
            "#!/bin/sh\ntouch \"$GW_HEAVY_LOG\"\nshift\nexec \"$@\"\n",
            encoding="utf-8",
        )
        heavy.chmod(0o700)
        self.environment = {
            **os.environ,
            "PATH": f"{bindir}:{os.environ['PATH']}",
            "GW_TEST_LOG": str(self.log),
            "GW_TEST_CWD_LOG": str(self.cwd_log),
            "GW_HEAVY_LOG": str(self.root / "heavy-invoked"),
            "GRADLE_USER_HOME": str(self.root / "user-home"),
            "CI": "true",
        }

    def tearDown(self):
        self.temporary.cleanup()

    def run_gw(self, *args, ci=True, exit_code="0", cwd=None):
        environment = {**self.environment, "GW_TEST_EXIT": exit_code}
        if not ci:
            environment.pop("CI", None)
        return subprocess.run([str(self.root / "gw"), *args], cwd=cwd, env=environment, check=False)

    def test_ci_passes_arguments_and_child_exit_code_without_heavy(self):
        result = self.run_gw("build", "--scan", ci=True, exit_code="23")

        self.assertEqual(result.returncode, 23)
        self.assertEqual(self.log.read_text(encoding="utf-8").splitlines(), ["build", "--scan"])
        self.assertFalse(Path(self.environment["GW_HEAVY_LOG"]).exists())

    def test_local_run_uses_heavy_and_preserves_gradle_arguments(self):
        result = self.run_gw("test", "--info", ci=False)

        self.assertEqual(result.returncode, 0)
        self.assertEqual(
            self.log.read_text(encoding="utf-8").splitlines(),
            ["test", "--info"],
        )
        self.assertTrue(Path(self.environment["GW_HEAVY_LOG"]).is_file())

    def test_explicit_gradle_user_home_is_not_modified_by_gw(self):
        explicit_home = Path(self.environment["GRADLE_USER_HOME"])
        explicit_home.mkdir()
        sentinel = explicit_home / "caller-data"
        sentinel.write_text("keep", encoding="utf-8")

        result = self.run_gw("help", ci=True)

        self.assertEqual(result.returncode, 0)
        self.assertEqual(list(explicit_home.iterdir()), [sentinel])

    def test_invocation_from_another_directory_keeps_that_gradle_working_directory(self):
        caller = self.root / "caller directory"
        caller.mkdir()

        result = self.run_gw("help", ci=True, cwd=caller)

        self.assertEqual(result.returncode, 0)
        self.assertEqual(self.cwd_log.read_text(encoding="utf-8").strip(), str(caller))

    def test_just_gradle_recipes_do_not_bypass_the_mise_wrapper(self):
        repository = Path(__file__).resolve().parents[1]
        recipe_files = [repository / "justfile", *repository.glob(".just/**/*.just")]
        bypasses = [
            f"{path.relative_to(repository)}:{number}: {line.strip()}"
            for path in recipe_files
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1)
            if re.match(r"\s+(?:time\s+)?(?:env\s+[^\n]*\s)?\./(?:gw|gradlew)(?:\s|$)", line)
        ]

        self.assertEqual(bypasses, [])

    @unittest.skipUnless(MISE, "mise is required for command-wrapper integration")
    def test_mise_entry_points_preserve_wrapper_arguments_and_exit_code(self):
        fixture = self.root / "mise-fixture"
        fixture.mkdir()
        (fixture / "mise.toml").write_text(
            '[wrappers.gradle]\ncommand = "{{ config_root }}/gw"\n', encoding="utf-8"
        )
        wrapper = fixture / "gw"
        wrapper.write_text(
            '#!/usr/bin/env bash\nprintf \'%s\\n\' "$@" >"$WRAPPER_LOG"\nexit 37\n',
            encoding="utf-8",
        )
        wrapper.chmod(0o700)
        (fixture / "mise-tasks").mkdir()
        task = fixture / "mise-tasks/wrapper-probe"
        task.write_text("#!/usr/bin/env bash\ngradle build --scan\n", encoding="utf-8")
        task.chmod(0o700)
        log = fixture / "wrapper-arguments"
        environment = {**os.environ, "WRAPPER_LOG": str(log)}
        entry_points = (
            [MISE, "exec", "--", "gradle", "build", "--scan"],
            ["bash", "-c", 'eval "$(mise activate bash)"; gradle build --scan'],
            ["bash", "-c", 'eval "$(mise activate --shims bash)"; gradle build --scan'],
            [MISE, "run", "wrapper-probe"],
        )

        for command in entry_points:
            with self.subTest(command=command):
                result = subprocess.run(
                    command,
                    cwd=fixture,
                    env=environment,
                    check=False,
                    capture_output=True,
                    text=True,
                    timeout=15,
                )
                self.assertEqual(result.returncode, 37, result.stderr + result.stdout)
                self.assertEqual(log.read_text(encoding="utf-8").splitlines(), ["build", "--scan"])


if __name__ == "__main__":
    unittest.main()
