# Kurd Offline

A clean, standalone Android app module focused on local AI. Unlike the legacy `:app` module, it has no internet permission, cloud provider setup, Termux dependency, or external API. It runs GGUF inference locally through llama.cpp.

## Use

1. Build/install `offline-debug.apk`.
2. Download an open GGUF model with a phone browser or another device. Model weights are not packaged in the APK.
3. In Kurd Offline, import the `.gguf` file and load it.
4. Chat offline; prompts and responses stay on-device.

The first version is a local chat foundation. It does not yet claim Hermes feature parity or autonomous shell/file tools. Those can be added later as Android-native, approval-gated tools without enabling network access.

## Build

From `android/`, use JDK 17 and Android SDK 37. Download the verified `llama-kotlin-0.3.0.aar` to `app/libs/` as described in the parent [`README`](../README.md), then run:

```bash
gradle --no-daemon :offline:assembleDebug
```

Output: `offline/build/outputs/apk/debug/offline-debug.apk`.
