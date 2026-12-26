---
name: release-testng-eclipse-update-site
description: Release a new version of the TestNG Eclipse plug-in update site. Builds the p2 repository from the testng-eclipse repo with Tycho, copies it into the testng-eclipse-update-site repo (updatesites/, zipped/, composite XMLs, README), then commits and pushes. Use when asked to release, publish, or cut a new testng-eclipse / TestNG Eclipse plugin version or update site.
---

Two sibling repos are involved. Confirm both paths with the user if they differ:

- `SRC` = `/Users/xuqing.tan/workspace/my/testng-eclipse` (Tycho build; produces the p2 repo)
- `SITE` = `/Users/xuqing.tan/workspace/my/testng-eclipse-update-site` (published via GitHub; branch `main`; served at https://testng.org/testng-eclipse-update-site)

`SRC/new-release` and `SRC/scripts/upload-updatesite` publish to Bintray, which no longer exists. Do NOT use them. Release by copying into `SITE`.

## 0. Gather inputs

- `VERSION`, e.g. `7.12.0`. Ask if not given. Previous release: `git -C SRC describe --tags --abbrev=0`.
- Folder naming: `QUAL` = `<VERSION>.<yyyyMMddHHmm>` in UTC, e.g. `7.11.0.202503091801` (all existing `updatesites/` and `zipped/` folders follow this; the bare `<VERSION>/` folder holds only the composite XMLs). Take the timestamp from the build: `TZ=UTC stat -f %Sm -t %Y%m%d%H%M SRC/testng-eclipse-update-site/target/org.testng.eclipse.updatesite.zip`. Preferably build with `X.Y.Z-SNAPSHOT` so the bundle/feature versions inside the repo carry the same qualifier; building with plain `X.Y.Z` yields jars versioned `X.Y.Z` (7.12.0 was released that way, folder renamed afterwards).
- Working tree of `SITE` must be clean: `git -C SITE status --short`. If not, stop and ask.

## 0b. Check the bundled TestNG (testng-p2) is the latest

The release bundles `org.testng` from the `testng-p2-repo` in `SRC/pom.xml` (`https://testng.org/testng-p2-update-site/<ver>/`); `SRC/target-platform.target` references the same site. Both must point at the latest published version before building.

```bash
LATEST=$(curl -fsS https://testng.org/testng-p2-update-site/compositeContent.xml | grep -o '<child location="[^"]*"' | tail -1 | sed 's/.*location="//;s/"//')
CURRENT=$(grep -o 'testng-p2-update-site/[0-9][^/]*/' SRC/pom.xml | head -1 | cut -d/ -f2)
CURRENT_TP=$(grep -o 'testng-p2-update-site/[0-9][^/]*/' SRC/target-platform.target | head -1 | cut -d/ -f2)
echo "latest=$LATEST pom=$CURRENT target-platform=$CURRENT_TP"
```

The root composite lists versions oldest first, so the last `<child>` is the latest. Confirm `https://testng.org/testng-p2-update-site/$LATEST/compositeContent.xml` returns 200.

If `CURRENT` or `CURRENT_TP` differs from `LATEST`, update the URL in `pom.xml` and `target-platform.target` to `LATEST`. If `LATEST` is newer than `<VERSION>`'s TestNG expectation, or the user wants to pin an older TestNG, ask before changing. After the build (step 2), confirm the TestNG bundle matches: `ls SRC/testng-eclipse-update-site/target/repository/plugins | grep '^org.testng_'` must show the `LATEST` version (e.g. `org.testng_7.12.0.r<timestamp>.jar`), not an older one.

## 1. Set the version in SRC

```bash
cd SRC && scripts/set-version <VERSION>
```

This edits `pom.xml`, the feature/plugin `pom.xml`s, `feature.xml` and `MANIFEST.MF` files (uncommitted changes in `SRC`; leave them for the user to commit unless asked).

## 2. Build (JDK 17+)

```bash
cd SRC && ./mvnw -e -Dci clean install
```

Output: `SRC/testng-eclipse-update-site/target/repository/` (p2 repo) and `.../target/org.testng.eclipse.updatesite.zip`.

Known failures:

- `PKIX path building failed` / `unable to find valid certification path`: a TLS-intercepting proxy (Zscaler) is re-signing HTTPS and the JDK `cacerts` lacks its root. Fix without touching the JDK:
  ```bash
  JH=$(java -XshowSettings:properties -version 2>&1 | awk '/java.home/{print $3}')
  mkdir -p ~/.m2/certs && cp "$JH/lib/security/cacerts" ~/.m2/certs/cacerts-zscaler && chmod u+w ~/.m2/certs/cacerts-zscaler
  security find-certificate -a -c "Zscaler" -p /Library/Keychains/System.keychain ~/Library/Keychains/login.keychain-db > /tmp/zs.pem
  keytool -importcert -noprompt -trustcacerts -alias zscaler-root -file /tmp/zs.pem -keystore ~/.m2/certs/cacerts-zscaler -storepass changeit
  export MAVEN_OPTS="-Djavax.net.ssl.trustStore=$HOME/.m2/certs/cacerts-zscaler -Djavax.net.ssl.trustStorePassword=changeit"
  ```
  Skip if `~/.m2/certs/cacerts-zscaler` already exists. `-Djavax.net.ssl.trustStoreType=KeychainStore` does NOT work for Maven's resolver.
- `Could not mirror artifact ... Server returned HTTP code: 403` while assembling the repository: transient and on a different artifact each run (the same URLs return 200 with curl). Re-run the same command; Tycho caches downloaded artifacts, and it passed on the 2nd attempt. Retry up to ~3 times before investigating.

Success = `BUILD SUCCESS` and `target/org.testng.eclipse.updatesite.zip` exists. Check `features/` contains `org.testng.eclipse_<built version>.jar`.


## 3. Copy into SITE

Layout in `SITE`:

| Path | Content |
| --- | --- |
| `updatesites/<QUAL>/` | copy of `target/repository/` |
| `zipped/<QUAL>/org.testng.eclipse.updatesite.zip` | the zip |
| `<VERSION>/compositeArtifacts.xml`, `compositeContent.xml` | composite pointing at `../updatesites/<QUAL>` |
| root `compositeArtifacts.xml`, `compositeContent.xml` | list of `<child location="<VERSION>"/>`, oldest first |
| `README.md` | versioned URL list, newest first |

Folder names under `updatesites/` and `zipped/` MUST be `<VERSION>.<yyyyMMddHHmm>` (UTC). NEVER copy into a bare `<VERSION>` folder there. Derive `QUAL` first, then copy:

```bash
T=SRC/testng-eclipse-update-site/target
QUAL=<VERSION>.$(TZ=UTC stat -f %Sm -t %Y%m%d%H%M $T/org.testng.eclipse.updatesite.zip)
echo "$QUAL"   # must match ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]{12}$
mkdir -p SITE/updatesites/$QUAL SITE/zipped/$QUAL SITE/<VERSION>
cp -R $T/repository/. SITE/updatesites/$QUAL/
cp $T/org.testng.eclipse.updatesite.zip SITE/zipped/$QUAL/
```

Per-version composites: if `SITE/<VERSION>/` already exists (re-release of the same X.Y.Z), only change the `<child location="../updatesites/...">` line in both XMLs. Otherwise copy the previous version's two XMLs and replace the child location with `../updatesites/<QUAL>`.

Root composites and README, only for a NEW `<VERSION>` (skip for a re-release):

- Add `    <child location="<VERSION>"/>` (4-space indent) after the last `<child>` in both root XMLs.
- Add `* https://testng.org/testng-eclipse-update-site/<VERSION>` as the first bullet under "Versioned update site URL:" in `README.md`.

Use the `edit` tool or a script that writes real newlines. macOS `sed -i '' 's/x/&\ny/'` does NOT insert a newline here and joins the lines.

Verify: `ls SITE/updatesites SITE/zipped | grep <VERSION>` shows only `<VERSION>.<12 digits>` names (no bare `<VERSION>`); `git -C SITE diff` shows exactly one added line in each of the 3 edited files; `git -C SITE status --short` shows the new `<VERSION>/`, `updatesites/<QUAL>/`, `zipped/<QUAL>/`.

## 4. Commit and push SITE

Only after the user has OK'd it (push is public):

```bash
cd SITE && git add -A && git commit -m "release <QUAL>" && git push
```

Commit message history: `release 7.11.0.202503091801`, `release 7.12.0.202611210213`. Use `release <QUAL>`.

## 5. Verify the published downloads

Download every published file, composite XMLs included, and compare it with `SITE`. A header check (`curl -I`) is not enough: a scanning proxy (Zscaler) answered `HEAD` with 200 while `GET` returned a 403 "being analyzed" page, which Eclipse reports as `Artifact not found`. Downloading also starts the scan before users install.

Run the block in the background: it can take more than 15 minutes.

```bash
cd SITE || exit 1
BASE=https://testng.org/testng-eclipse-update-site
PENDING=$(mktemp) STILL=$(mktemp)
git ls-files updatesites/<QUAL> zipped/<QUAL> <VERSION> compositeArtifacts.xml compositeContent.xml > "$PENDING"
grep -q '^updatesites/' "$PENDING" || { echo "no release files: check <QUAL>"; exit 1; }
for round in $(seq 10); do
  while read -r f; do
    curl -fsS --connect-timeout 30 --max-time 300 "$BASE/$f" 2>/dev/null | cmp -s - "$f" || echo "$f"
  done < "$PENDING" > "$STILL"
  cp "$STILL" "$PENDING"
  [ -s "$PENDING" ] || break
  sleep 90
done
cat "$PENDING"
echo "unverified: $(($(wc -l < "$PENDING")))"
```

The release passes only if the last line is `unverified: 0`. The retries cover the GitHub Pages deployment, cached composites and the scan. Otherwise, look at a listed file with `curl -sS -D - "https://testng.org/testng-eclipse-update-site/<file>" | head -50` and report it; do not call the release done.

## 6. Report

State: version and `QUAL`, the commit hash, the result of step 5, the URL `https://testng.org/testng-eclipse-update-site/<VERSION>`, and whether the `SRC` version-bump changes are still uncommitted (commit them as `release <VERSION>` if the user asks). Optionally offer to tag `SRC` (`git tag -a <VERSION> -m "release <VERSION>"`; the old `new-release` script did this) and to update the update-site table in `SRC/README.md`; do neither without being asked.
