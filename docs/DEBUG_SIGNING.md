# APK signing

Debug APKs built by CI use an ephemeral signing key unless all four owner-managed development signing secrets are configured. Android rejects in-place updates signed by a different certificate. Uninstalling can remove app-local playlists and favorites; preserve data before uninstalling.

A production release needs an owner-controlled, securely backed-up persistent release signing key, a documented rotation/recovery plan, and a signed release build. Never commit a keystore or password. The repository does not supply a production key; unsigned release outputs are not installable production releases.
