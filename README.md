<div align="center">
  <img src="assets/ic_launcher-playstore.png" alt="Anylist app icon" width="160" height="160" />

# Anylist

A multi-platform Material Design YouTube Music client.

**by @engineerkatanya** · [GitHub: Gtpsgg](https://github.com/Gtpsgg)
</div>

## Build

The Android APK is built on GitHub Actions, no local tools needed:

1. **Actions → 1 - Unzip Source** (only when the source ZIP in the repo root is new).
2. **Actions → 2 - Build APK → Run workflow**, then choose `debug`, `release` or `both`.
3. Download `Anylist-<type>-apk` from the run's *Artifacts*. The run summary lists build errors and warnings.

Release builds are signed with the keystore in the repository secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`.
Without them a temporary key is generated, so the APK installs but cannot update an install signed by another key.

## License and origin

Anylist is a modified version of [Metrolist](https://github.com/MetrolistGroup/Metrolist) by MetrolistGroup and its contributors, licensed under the **GNU General Public License v3.0**.
This version was modified in 2026 by @engineerkatanya: rebranding (name, icons, credits), a redesigned library header and now-playing page.
The full license text is in [LICENSE](LICENSE) and the original copyright notices in the source files are kept unchanged.
