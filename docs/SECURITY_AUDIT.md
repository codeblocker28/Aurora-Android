# Publication security summary

Status: **not ready for public release until the remaining checks are resolved and the owner approves publication.** This is a scoped review, not a guarantee of security. It covers the Android source, JNI and host tests, build configuration, resolved dependencies, workflow and publication snapshot. The snapshot excludes the prototype and sample artwork; no development history or LFS objects are included.

## Checks and findings

- The previous development audit identified untrusted MediaSession connections; the current service accepts Aurora, Android-trusted and Media3 notification controllers and rejects other controllers. A regression test exercises the callback. Actual headset, lock-screen and notification interoperability after dependency changes still needs hardware testing.
- The external activity accepts `content:` VIEW URIs. Its reader uses Android `MediaExtractor` to identify an audio track; access is constrained by provider permissions. SAF grants are persisted where available. Exported components, provider permissions, cleartext restrictions and release debuggability require final merged-manifest verification against the final APK.
- Native file descriptor ownership, decoder locking, resource cleanup and bounded PCM reads were reviewed. Host vectors include seek, corrupt and truncated files. Sanitizer results are recorded in release notes. Fuzzing, all Android ABIs and adversarial providers are not exhaustively covered.
- Android backup remains enabled; playlists, metadata, playback settings and selected-folder URI strings may be included in backup depending on Android and provider behavior. Lifecycle diagnostics are excluded from cloud backup and device transfer by explicit backup rules; previously created backups are not retroactively changed. Persisted URI permissions may not survive restoration and a folder may need to be selected again. Do not assume all user data remains only on-device. Diagnostic reports are copied only on user request and can contain device or playback details.
- Embedded artwork is capped at 8 MiB for caching, but Android's metadata retriever can allocate an embedded picture before Aurora checks its size. Oversized or malformed content may cause memory pressure. This is a residual Medium availability risk; disabling artwork or changing backup behavior requires a separate product decision.
- Preferred USB mixer acquisition remains disabled. Existing mixer cleanup ownership barriers remain fail-closed. AudioTrack output configuration is not proof of bit-perfect hardware output.

## Dependency review

The initially resolved application Guava 33.3.1 was affected by GHSA-xxph-c9ww-hj94 (untrusted serialized data can cause memory exhaustion). The snapshot selects 33.7.2-android, with 33.7.2-jre in unit tests. Bouncy Castle 1.78.1 was present only in unit-test dependencies and matched five advisories; the test configuration selects 1.85. OSV returned no matches for the 192 resolved Android and test runtime coordinates after updates; GitHub advisory queries returned no matches for the updated Guava and Bouncy Castle coordinates. These are point-in-time checks, not proof of security. The update requires the full build and playback tests documented in release notes.

NVD's `libFLAC` keyword search returned historical issues affecting versions before 1.3.1 and an encoder issue reported for 1.5.0; the vendored 1.4.3 decoder is outside those stated ranges, and the affected 1.5.0 encoder scenario is not used by Aurora. GitHub's upstream security advisory list returned no published entries. These checks do not establish complete libFLAC advisory coverage. The GitHub 1.4.3 source archive matches the recorded SHA-256; unused examples and test/documentation data are excluded from this snapshot.

## Supply chain and privacy boundaries

Gradle wrapper distribution checksum is pinned. The CI workflow has read-only contents permission, pinned action commit SHAs, no `pull_request_target`, and no untrusted workflow input embedded in shell. CI signing is optional and must use owner-managed secrets; release signing is not configured. The resolved build-tool graph is included in the inventory. The baseline scan returned 60 distinct advisory matches across 15 build-time components; the updated candidate results are recorded below. See [build-tool advisories](BUILD_TOOL_ADVISORIES.md). The baseline TensorFlow artifact lacked confirmed license metadata; the updated candidate replaces it as described below. SDK/NDK toolchain licenses, complete binary NOTICE obligations, and an independent legal review remain incomplete. The runtime/test inventory is in [DEPENDENCY_INVENTORY.md](DEPENDENCY_INVENTORY.md).

The merged release manifest has no Internet permission, but Android backup is enabled and system/provider behavior is outside the app's direct control. No analytics or advertising SDK was identified in this scoped review. Secret scanning and artifact checks should be rerun on every publication candidate; results are not proof that no secret or personal data exists.

Dependabot configuration is present. GitHub dependency review, secret scanning, push protection and CodeQL must be verified and enabled by the owner where supported; the configuration alone does not establish they are active. See [SECURITY.md](../SECURITY.md) for private reporting.

## Validation record

On 2026-11-27, Gitleaks found no secrets in the staged clean snapshot; a separate scan of the locally available development history found no secrets. That history contains personal metadata and is deliberately excluded from this new root. These scans cannot establish the absence of all sensitive information. The clean candidate's debug and release lint runs each reported 29 warnings and no errors; they include dependency update suggestions, API and launcher-resource warnings, intentional MediaSession exposure, and lifecycle/static-reference and ignored-future warnings that require continued review. The previous snapshot build executed 130 unit tests successfully, compiled instrumentation, and passed both normal and address/undefined-sanitized host-native tests. Android instrumentation and physical-device tests for this candidate were not executed.

The baseline 60 build-time advisory matches included three rated Critical and 23 rated High; they were version matches, not confirmed exploitable defects in Aurora. Their applicability and remediation are not yet established, and they remain a publication gate. One build-only component has unresolved redistribution terms. A complete third-party NOTICE review also remains open.

## Subsequent blocker review

The project owner selected Apache License 2.0 for Aurora original source. The baseline 60 build-time advisory matches are inventoried individually with dependency paths, reported fixes, and critical-trigger details in [BUILD_TOOL_ADVISORIES.md](BUILD_TOOL_ADVISORIES.md); all remain uncertain pending application-specific analysis and compatibility validation. No unsafe forced transitive upgrades were made. TensorFlow Lite metadata 0.1.0-rc2 has no license in the cached artifact POM or JAR; TensorFlow Lite Support upstream declares Apache 2.0, but correspondence to this exact binary is not established. The baseline artifact was replaced; third-party binary notices remain a publication blocker.

The artwork size limit is applied after Android MediaMetadataRetriever allocates embedded picture bytes; a reliable pre-allocation bound is not available through this API. The risk remains open rather than removing artwork or claiming a bounded decode.

## AGP 8.10.1 remediation candidate

The AGP and Gradle parent upgrade reduces the OSV build-time graph from 60 to 49 distinct matches, with no new advisory IDs in this comparison. Three Critical and 20 High remain uncertain. The older counts and references above describe the baseline. See the current table in BUILD_TOOL_ADVISORIES.md for exact IDs and constraints. TensorFlow Lite metadata 0.1.0-rc2 has been replaced by build-only 0.2.0, whose published POM declares Apache 2.0; complete transitive binary NOTICE review remains open.
