# Releasing Xuv 500 Sense

`.github/workflows/release.yml` builds, tests, signs and publishes the app when a version tag is
pushed. It needs a signing key that only the owner holds.

## Once

1. Create the key, and choose the passwords yourself:

   ```
   keytool -genkeypair -v -keystore xuv.jks -alias xuv -keyalg RSA -keysize 4096 -validity 10000
   ```

   Keep `xuv.jks` and its passwords in two safe places outside this folder. **Without them no
   installed copy can ever be updated again.** The repository ignores `*.jks`.
2. Add four secrets under GitHub → Settings → Secrets and variables → Actions:
   `XUV_KEYSTORE_BASE64` (the file as Base64 text), `XUV_KEYSTORE_PASSWORD`, `XUV_KEY_ALIAS`,
   `XUV_KEY_PASSWORD`.
3. A phone that has a build signed with the test key must uninstall once before the first real
   release. Make a backup inside Xuv 500 Sense first and restore it afterwards.

## Every release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and update `PROGRESS.md`.
2. Run the checks, install the release build, and try it in the parked car.
3. Merge to `main`, then tag: `git tag v1.0.0` and `git push origin v1.0.0`.
4. The release appears with `Xuv500Sense.apk` and `Xuv500Sense.apk.sha256`. Install that file on a phone.

## Previews

Until the key exists, a version can be published as a pre-release with a tag such as `v0.6.0-dev`,
which does not start the workflow above. Attach the release build as `Xuv500Sense.apk` and say that it is
signed with a test key. Its link names the tag, because `latest` skips pre-releases.

## The download link

The file name never changes, so this always gives the newest release that is not a pre-release:

`Xuv500Sense.apk`

Version, date, size and download count come from
`your release API endpoint`.

```html
<a id="xuv" href="Xuv500Sense.apk">Download Xuv 500 Sense for Android</a>
<script>
  // The link works without this; it only adds the version and the size.
  fetch("your release API endpoint")
    .then(r => r.ok ? r.json() : Promise.reject())
    .then(release => {
      const apk = release.assets.find(a => a.name === "Xuv500Sense.apk");
      if (apk) document.getElementById("xuv").textContent =
        `Download Xuv 500 Sense ${release.tag_name.slice(1)} (${(apk.size / 1048576).toFixed(1)} MB)`;
    }).catch(() => {});
</script>
```

Tell visitors: Android 8 or newer, allow installs from the browser when asked, and which cars
work (see [compatibility.md](compatibility.md)).
