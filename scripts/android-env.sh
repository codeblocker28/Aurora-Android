#!/usr/bin/env sh
# Workspace-local Android build environment for Codex Cloud.
export JAVA_HOME=/workspace/.toolchains/jdk17
export ANDROID_HOME=/workspace/.android-sdk
export ANDROID_SDK_ROOT=/workspace/.android-sdk
export ANDROID_USER_HOME=/workspace/.android-user
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmake/3.22.1/bin:$PATH"
