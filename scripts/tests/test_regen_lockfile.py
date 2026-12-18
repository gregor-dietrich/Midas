"""Exercise scripts/regen-lockfile.sh and the frontend manifest it commits, without Maven, pnpm or network access."""

import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

REPOSITORY = Path(__file__).resolve().parents[2]
STALE = ("package.json", "pnpm-lock.yaml", "pnpm-workspace.yaml", "node_modules/stale.txt")
SEEDED = 'minimumReleaseAge: 1440\nminimumReleaseAgeExclude:\n  - "@vaadin/*"\n'


class CommittedManifestTest(unittest.TestCase):
    def test_workspace_holds_release_age_settings(self):
        lines = (REPOSITORY / "midas-gui/pnpm-workspace.yaml").read_text(encoding="utf-8").splitlines()

        self.assertIn("overrides:", lines)
        # Vaadin writes the file in its own YAML style: a leading "---", list items not indented.
        self.assertEqual(
            lines[: lines.index("overrides:")],
            ["---", "minimumReleaseAge: 1440", "minimumReleaseAgeExclude:", '- "@vaadin/*"'],
        )
        # Nothing follows the overrides at the top level.
        self.assertTrue(all(line.startswith("  ") for line in lines[lines.index("overrides:") + 1 :]))

    def test_lockfile_records_no_registry_url(self):
        lines = (REPOSITORY / "midas-gui/pnpm-lock.yaml").read_text(encoding="utf-8").splitlines()

        # Package keys and resolutions only: a package's deprecation message may hold a link.
        checked = [line for line in lines if line.endswith(":") or line.lstrip().startswith("resolution:")]
        self.assertEqual([line for line in checked if "tarball:" in line or "://" in line], [])

    def test_package_json_names_no_package_manager(self):
        # pnpm would silently run as the version the field names instead of the one Vaadin pins.
        package = json.loads((REPOSITORY / "midas-gui/package.json").read_text(encoding="utf-8"))

        self.assertNotIn("packageManager", package)


class RegenLockfileTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.frontend = self.root / "frontend"
        self.npmrc = self.frontend / ".npmrc"
        (self.root / "scripts").mkdir()
        shutil.copy(REPOSITORY / "scripts/regen-lockfile.sh", self.root / "scripts")
        (self.root / "devkit/scripts/lib").mkdir(parents=True)
        (self.root / "devkit/scripts/lib/get_maven.sh").write_text('MVN_CMD="$PROJECT_ROOT/mvn"\n')
        (self.frontend / "node_modules").mkdir(parents=True)
        for name in STALE:
            (self.frontend / name).write_text("stale\n")

    def run_regen(self, generated=("package.json", "pnpm-lock.yaml"), ending=""):
        """Run regen-lockfile.sh with a fake Maven that writes the given manifest files, as Vaadin would.

        The fake Maven refuses to run while package.json, pnpm-lock.yaml or node_modules exists, and runs the shell
        command `ending` last."""
        writes = "".join(f"echo generated > frontend/{name}\n" for name in generated)
        mvn = self.root / "mvn"
        mvn.write_text(
            "#!/bin/sh\n"
            'echo "$@" > mvn.args\n'
            "for stale in package.json pnpm-lock.yaml node_modules; do\n"
            '    if [ -e "frontend/$stale" ]; then echo "stale $stale present" >&2; exit 1; fi\n'
            "done\n"
            "cp frontend/pnpm-workspace.yaml workspace.seen\n"
            "printf 'overrides:\\n  x: 1\\n' >> frontend/pnpm-workspace.yaml\n"
            "echo generated > frontend/.npmrc\n" + writes + ending
        )
        mvn.chmod(0o755)
        exported = {
            "PROJECT_ROOT": str(self.root),
            "DEVKIT": str(self.root / "devkit"),
            "FRONTEND_DIR": "frontend",
            "REVISION": "1.2.3",
        }
        return subprocess.run(
            ["bash", "scripts/regen-lockfile.sh"],
            cwd=self.root,
            env={**os.environ, **exported},
            capture_output=True,
            text=True,
            check=False,
        )

    def assert_refused_before_any_change(self, result):
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse((self.root / "mvn.args").exists())
        for name in STALE:
            self.assertEqual((self.frontend / name).read_text(), "stale\n", name)

    def test_recreates_manifests_from_scratch(self):
        result = self.run_regen()

        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual((self.root / "workspace.seen").read_text(), SEEDED)
        arguments = (self.root / "mvn.args").read_text().split()
        for argument in (
            "clean",
            "compile",
            "-Pproduction",
            "-Drevision=1.2.3",
            "-Dvaadin.ci.build=false",
            "-Dvaadin.force.production.build=true",
            "-Dvaadin.clean.build.frontend.files=false",
        ):
            self.assertIn(argument, arguments)
        self.assertEqual(arguments[arguments.index("-pl") + 1], "frontend")
        self.assertFalse(self.npmrc.exists())
        self.assertNotIn("git restore", result.stderr)
        self.assertEqual((self.frontend / "package.json").read_text(), "generated\n")
        self.assertEqual((self.frontend / "pnpm-lock.yaml").read_text(), "generated\n")
        self.assertEqual((self.frontend / "pnpm-workspace.yaml").read_text(), SEEDED + "overrides:\n  x: 1\n")

    def test_removes_vaadins_npmrc_and_names_the_recovery_when_interrupted_or_failed(self):
        recovery = "git restore frontend/package.json frontend/pnpm-lock.yaml frontend/pnpm-workspace.yaml"
        for ending in ("exit 1", 'kill -TERM "$PPID"'):
            with self.subTest(ending=ending):
                result = self.run_regen(ending=ending)

                self.assertNotEqual(result.returncode, 0)
                self.assertTrue((self.root / "workspace.seen").is_file())  # Maven got as far as writing the .npmrc
                self.assertFalse(self.npmrc.exists())
                self.assertIn(recovery, result.stderr)

    def test_refuses_an_existing_npmrc(self):
        registry = "registry=https://example.invalid\n"
        self.npmrc.write_text(registry)

        self.assert_refused_before_any_change(self.run_regen())
        self.assertEqual(self.npmrc.read_text(), registry)

    def test_refuses_a_dangling_npmrc_symlink(self):
        self.npmrc.symlink_to("missing")

        self.assert_refused_before_any_change(self.run_regen())
        self.assertTrue(self.npmrc.is_symlink())

    def test_fails_when_a_manifest_is_not_generated(self):
        for missing, generated in (("pnpm-lock.yaml", "package.json"), ("package.json", "pnpm-lock.yaml")):
            with self.subTest(missing=missing):
                result = self.run_regen((generated,))

                self.assertNotEqual(result.returncode, 0)
                self.assertIn(f"{missing} is missing", result.stderr)


if __name__ == "__main__":
    unittest.main()
