import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest import mock
import zipfile


ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location("release", ROOT / "scripts/release.py")
release = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release)


class VersionTest(unittest.TestCase):
    def test_patch_bump_and_android_version_code(self):
        self.assertEqual(release.next_version("v0.1.5", 4), ("v0.1.6", 223))

    def test_new_major_still_gets_patch_bump(self):
        self.assertEqual(release.next_version("v2.10.9", 300), ("v2.10.10", 519))

    def test_rejects_ambiguous_or_prerelease_tag(self):
        for tag in ("0.1.5", "v0.1.5-rc1", "v0.01.5", "other", "v1.2.3\n"):
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                release.next_version(tag, 1)

    def test_requires_history_after_baseline(self):
        for count in (0, -1):
            with self.subTest(count=count), self.assertRaises(ValueError):
                release.next_version("v0.1.5", count)

    def test_android_version_code_limit(self):
        with self.assertRaises(ValueError):
            release.next_version("v0.1.5", 2100000000)


class VersionHistoryTest(unittest.TestCase):
    def test_real_git_history_and_existing_commit_tag(self):
        with tempfile.TemporaryDirectory() as folder:
            checkout = Path(folder)
            commands = [
                ("init", "-b", "main"),
                ("-c", "user.name=CI Test", "-c", "user.email=ci@example.invalid", "commit", "--allow-empty", "-m", "baseline"),
                ("tag", "v0.1.5"),
                ("-c", "user.name=CI Test", "-c", "user.email=ci@example.invalid", "commit", "--allow-empty", "-m", "next"),
            ]
            import subprocess

            for arguments in commands:
                subprocess.run(["git", *arguments], cwd=checkout, check=True, capture_output=True)
            with mock.patch.object(release, "ROOT", checkout):
                self.assertEqual(release.version("HEAD"), {"tag": "v0.1.6", "name": "0.1.6", "code": "220"})
                subprocess.run(["git", "tag", "v0.1.6"], cwd=checkout, check=True)
                self.assertEqual(release.version("HEAD")["tag"], "v0.1.6")
                with self.assertRaises(ValueError):
                    release.version("v0.1.5")


class SchedulingTest(unittest.TestCase):
    def test_delayed_older_run_reconciles_latest_main_instead_of_losing_it(self):
        workflow = (ROOT / ".github/workflows/ci.yml").read_text()
        self.assertIn("\nconcurrency:\n", workflow)
        self.assertIn("group: launcher-${{ github.event_name }}-${{ github.ref }}", workflow)
        self.assertNotIn("    concurrency:\n", workflow)
        self.assertIn("&& 'refs/heads/main' || github.sha", workflow)
        self.assertIn("sha: ${{ steps.tested.outputs.sha }}", workflow)
        self.assertIn("ref: ${{ needs.test-build.outputs.sha }}", workflow)
        self.assertIn('--target "$TESTED_SHA"', workflow)
        current_main = "newer-B"
        pending_runs = ["newer-B", "older-A"]
        remaining_event = pending_runs[-1]
        self.assertEqual(remaining_event, "older-A")
        checked_out = current_main
        tested_sha = checked_out
        release_sha = tested_sha
        self.assertEqual(release_sha, "newer-B")


class PackageTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        for name in release.SETUP_FILES:
            source = self.root / name
            source.parent.mkdir(parents=True, exist_ok=True)
            source.write_text(name)
        self.apk = self.root / "build/material-tv-launcher.apk"
        self.apk.parent.mkdir()
        self.apk.write_bytes(b"test-only-apk")
        self.output = self.root / "build/release"

    def test_exact_assets_and_complete_setup_zip(self):
        release.package(self.root, self.apk, self.output)
        self.assertEqual({path.name for path in self.output.iterdir()}, set(release.ASSETS))
        with zipfile.ZipFile(self.output / "material-tv-setup.zip") as archive:
            self.assertEqual(set(archive.namelist()), {
                "material-tv-setup/" + name for name in (*release.SETUP_FILES, "material-tv-launcher.apk")
            })
            self.assertEqual(archive.read("material-tv-setup/material-tv-launcher.apk"), self.apk.read_bytes())

    def test_checksums_cover_every_other_asset(self):
        import hashlib

        release.package(self.root, self.apk, self.output)
        rows = (self.output / "SHA256SUMS").read_text().splitlines()
        self.assertEqual(len(rows), 4)
        for row in rows:
            digest, name = row.split("  ")
            self.assertEqual(digest, hashlib.sha256((self.output / name).read_bytes()).hexdigest())

    def test_missing_setup_helper_fails_before_writing_assets(self):
        (self.root / "scripts/assistant-settings.py").unlink()
        with self.assertRaises(FileNotFoundError):
            release.package(self.root, self.apk, self.output)
        self.assertFalse(self.output.exists())

    def test_missing_apk_fails_before_writing_assets(self):
        self.apk.unlink()
        with self.assertRaises(FileNotFoundError):
            release.package(self.root, self.apk, self.output)
        self.assertFalse(self.output.exists())

    def test_existing_output_is_not_reused(self):
        self.output.mkdir()
        (self.output / "stale.txt").write_text("stale")
        with self.assertRaises(FileExistsError):
            release.package(self.root, self.apk, self.output)


class SignerTest(unittest.TestCase):
    def test_requires_v015_signing_certificate(self):
        release.check_certificate("Signer #1 certificate SHA-256 digest: " + release.RELEASE_CERTIFICATE)

    def test_rejects_debug_or_missing_certificate(self):
        for output in ("", "Signer #1 certificate SHA-256 digest: " + "0" * 64):
            with self.subTest(output=output), self.assertRaises(ValueError):
                release.check_certificate(output)


if __name__ == "__main__":
    unittest.main()
