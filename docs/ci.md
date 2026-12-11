# Tests, APK builds and releases

`.github/workflows/ci.yml` runs on every pull request and every branch push. It
uses JDK 17, Android platform 34 and build-tools 34.0.0, runs the assistant/installer,
release-tool and Java capture regressions, prepares the checksum-pinned voice
runtime, then builds with `build.sh`. The `test-apk-and-setup` workflow artifact
contains an APK and setup bundle for seven days. These test APKs use a disposable
debug signer and cannot update a public release or another run's test APK.

## Automatic version scheme

On a main push, the complete workflow shares one concurrency group, including tests.
When admitted, it checks out the current main head, tests it, and hands that exact
SHA to the release job with all history and tags. It increments the patch component of the highest stable
`vMAJOR.MINOR.PATCH` tag reachable from that commit: `v0.1.5` becomes `v0.1.6`.
Non-stable tags are named in the log and ignored. An existing stable tag at the
same commit is reused, so a rerun cannot silently create another version for it.

Android's `VERSION_CODE` is `219 + git rev-list --count v0.1.5..HEAD`.
This increases from v0.1.5's code 219 as commits accumulate on main, including
squash merges, without making a version-bump commit or recursively triggering CI.
Rewriting main's history is unsupported. Runs are never cancelled mid-publication.
GitHub may replace pending runs, including with a delayed older push/rerun; whichever
run remains reconciles current main at checkout, not the possibly old event SHA.
Thus an older test completion cannot cancel an independently queued newer release.
Several fast merges can be combined into one release of the latest tested head.

The release job builds the APK again with the calculated version, checks that its
certificate matches v0.1.5, and publishes these five assets using `GITHUB_TOKEN`:

- `material-tv-launcher.apk`
- `install.sh`
- `uninstall.sh`
- `material-tv-setup.zip`
- `SHA256SUMS`

The ZIP matches v0.1.5's seven-file setup layout, including the voice installer,
assistant helper, Python settings helper and license. The checksum file covers
the other four assets. No database, migrations, app flags or app behavior change.

## One-time signing prerequisite: releases fail closed until configured

**GitHub authentication uses only `GITHUB_TOKEN`, but Android signing cannot.**
v0.1.5 is signed with a custom certificate, not a disposable Android debug key:

```text
Subject: CN=Rampeys Home
SHA-256: 3a98c868555813ab09c4ef25fd86b1a53fb573242f738f34dab0037d8e50cea9
```

This was inspected from the public v0.1.5 APK with `apksigner verify --print-certs`.
The private key cannot be recovered from that APK or from a GitHub token.
Generating a different key would make Android reject in-place updates. Therefore
the literal no-other-secrets requirement cannot safely be met for public releases.

The Captain must approve and configure the original release keystore as the Actions
secret `ANDROID_KEYSTORE_BASE64`, its password as `ANDROID_KEYSTORE_PASSWORD`, and
its alias as the Actions variable `ANDROID_KEY_ALIAS`. The key and keystore password
must match because that is what `build.sh` currently supports. Do not put any key,
password or encoded keystore in Git, PR comments, screenshots or logs. Do not use a
newly generated replacement key. No signing credential was accessed or configured
while preparing this change.

Until configured, tests and debug builds work, but the main release job stops with
an explicit signing prerequisite error before creating a tag or public release.
Signing material is written only to the job's temporary directory with private
permissions, then removed even if a later step fails. Fork/PR jobs cannot access
it. The release job alone gets `contents: write`; checkout does not retain tokens.

## Local checks

```bash
python3 -B -m unittest discover -s tests/assistant -p 'test_*.py'
python3 -B -m unittest discover -s tests/ci -p 'test_*.py'
bash tests/voice/run.sh
python3 scripts/prepare-voice.py
bash build.sh
python3 scripts/release.py package
```

`package` requires a fresh output folder (default `build/release`, which the next
`build.sh` run clears). Preview the version without tagging or publishing:

```bash
python3 scripts/release.py version --sha HEAD
```

Publication is intentionally not part of local verification. A failed publication
may leave a partial release; inspect its assets before rerunning. `gh release create`
refuses to overwrite an existing release rather than replacing public assets.
