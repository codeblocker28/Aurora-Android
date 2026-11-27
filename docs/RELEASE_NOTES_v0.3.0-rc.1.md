# Aurora 0.3.0-rc.1 — candidate

Aurora is an offline-first Android music player. The standard release uses Media3. Debug builds can opt into experimental libFLAC plus AudioTrack for supported FLAC. USB preferred mixer acquisition is disabled for compatibility, and physical bit-perfect output is not established.

This snapshot updates Guava and the test-only Bouncy Castle dependency to address published advisories. See [security audit](SECURITY_AUDIT.md) and [dependency inventory](DEPENDENCY_INVENTORY.md) for scope and remaining checks. The owner reported ten physical stabilization checks passing before this snapshot; dependency updates need renewed hardware testing.

There is no signed production release. CI debug APKs may use ephemeral signing, so in-place updates are not guaranteed; uninstalling may remove app-local data. The owner must approve any final release tag and repository publication.

The owner selected Apache License 2.0 for Aurora source. Lifecycle diagnostics are excluded from new Android cloud backups and device transfers. The build-tool advisory and third-party notice review remains incomplete; this candidate is not cleared for publication.

The AGP/Gradle build toolchain was updated to reduce build-time advisory matches. Remaining advisory and NOTICE review blocks publication. Playback engine code is unchanged.
