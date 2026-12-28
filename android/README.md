# Kurd Agent for Android

The Android APK embeds the Kurd Agent Python API and Kurdish web UI in a WebView. It also includes a llama.cpp-based native engine for GGUF models and stores settings, Hugging Face credentials, and model files in Android's private app storage. Minimum supported Android version is API 26 (Android 8.0); supported native ABIs are `arm64-v8a` and `x86_64`.

## Build a debug APK

Use JDK 17 and Android SDK 37. The build needs the upstream `llama-kotlin` 0.3.0 AAR in `app/libs/`; CI verifies its preinstalled SDK 37, downloads the AAR, and SHA-256-verifies it automatically. For a manual build:

```bash
mkdir -p app/libs
curl -fL https://github.com/ThalzeronLabs/llama-kotlin/releases/download/v0.3.0/llama-kotlin-0.3.0.aar -o app/libs/llama-kotlin-0.3.0.aar
echo '5a4af6eeaef31d580adbfb1914b117aff5ff3da79fff4012f70d3c3e4b456d16  app/libs/llama-kotlin-0.3.0.aar' | sha256sum -c
gradle --no-daemon :app:assembleDebug
```

The installable APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. The AAR is downloaded at build time rather than checked into Git. The upstream library is Apache-2.0 licensed and includes its third-party notices in the APK.

A GitHub Actions workflow builds the APK and publishes it as the `Kurd-Agent-Android-APK` artifact on pushes to the project branch or by manual dispatch. From Kurd Agent → Connections, the user can create a personal GitHub App through GitHub's App Manifest flow; no token is pasted and no build-time Client ID is required. The App requests only Contents, Workflows, Actions, and Pull requests read/write permissions (Metadata read is required by GitHub). The user enables **Device Flow** in the new App's settings, installs it and chooses **All repositories** → Save, then completes the GitHub device-login approval. The generated App Client ID and OAuth client secret are stored only in the app's private local settings so short-lived access tokens can refresh; the manifest private key and webhook secret are discarded and never bundled. GitHub actions are limited by the App's granted permissions; commits use feature branches and pull requests are never auto-merged. The existing Arena AI Coding Agent App is separate from the user-created Kurd Agent App.

## Use Hugging Face and offline local AI

In Settings, select **Android Local AI**, search the built-in GGUF catalog or choose a suggested model, then select a `.gguf` file and download it. Public repositories can be searched/downloaded without signing in. For private or gated repositories, create a Hugging Face OAuth App in your account settings and save its public Client ID from Connections; do not paste a Client Secret or access token. Kurd Agent performs the official device authorization and keeps the resulting short-lived access token in app-private storage; it is not sent with ordinary chat requests.

Downloading model weights requires internet and sufficient free storage. Once a GGUF is fully downloaded to the phone, inference runs through llama.cpp on the device; chat does not need the network. Model weights are not included in the APK. Start with a small quantized model and check its size, license, and memory requirements—large models may be too slow or may exceed a phone's available RAM. Only `arm64-v8a` and `x86_64` Android devices are supported by this build.

The existing Ollama and OpenAI-compatible provider choices remain available; Ollama's Hugging Face import flow is separate from Android Local AI.

## Run Hermes locally on the phone

In Settings → Hermes Agent, tap **Install and start the runtime on this phone**. Kurd Agent sends install/start commands to the official Termux app in background; normal setup and use should stay in Kurd Agent without opening Termux's terminal UI. Termux is a separate Android app/runtime host—the Hermes/Ollama runtime is **not bundled in Kurd Agent's APK**. If Termux is missing, install the official Termux app from F-Droid, open it once, then return to Kurd Agent. Grant Kurd Agent's `RUN_COMMAND` permission and enable **Termux → Settings → Allow external apps** if requested. The current installer supports ARM64 phones only. Settings shows the local runtime health check when Hermes is selected.

The installer adds the signed Hermes **canary** APT channel, installs the official Hermes package and Termux's Ollama package, builds the missing API-server Python dependency in Hermes' bundled environment, downloads `qwen3:1.7b`, configures a local Ollama endpoint, and starts Hermes' API Server on phone loopback. The API key is random and local to this app. This setup has no cloud inference API or paid model key; it needs internet data and several GB of temporary/download storage the first time, and enough phone RAM to run the model. Keep Kurd Agent's ongoing notification enabled so Android is less likely to stop the runtime; Android may still kill background work under memory pressure or battery policies.

Kurd Agent connects to `http://127.0.0.1:8642/v1` and uses Hermes Runs/approval controls. The runtime is isolated in Termux's Android app sandbox, not a container; do not give it access to sensitive shared files. Hermes `approvals.mode: manual` does not mean every generic file write is approval-gated. Pending approvals are surfaced in Kurd Agent where Hermes emits them.

**Troubleshooting and upstream caveat:** Hermes' Android/Termux distribution is still described by upstream as unreliable and canary-only. The installer includes a workaround for the currently reported missing API-server dependency, but upstream package or dependency changes can still make setup fail. The background script log is `~/.hermes/logs/kurd-agent-runtime.log`; Hermes gateway output is `~/.hermes/logs/kurd-agent-gateway.log`. If setup stalls, logs can be inspected from Termux when needed, but normal app use does not require opening its terminal. This workflow has not been validated on a physical phone in this workspace. Never expose the API port outside the device.

## Upgrade-safe signing

For Android to install future APKs over an existing installation, each build must use the same signing keystore and a higher version code. The workflow supports a persistent PKCS#12 keystore through these **repository Actions secrets**: `KURD_AGENT_KEYSTORE_BASE64`, `KURD_AGENT_KEYSTORE_PASSWORD`, and `KURD_AGENT_KEY_ALIAS`. Without them, GitHub's temporary debug key is used, so the APK will not be upgrade-compatible between CI runs. Never commit the private keystore or its password to this repository. Keep a secure backup of the signing key: losing it means users must uninstall before switching keys. After adding the three secrets, any Android-source push triggers a new signed build; the APK is published as a GitHub Actions artifact for 14 days. The workflow does not create or update a GitHub release.

Do not expose a model endpoint or this app's local API to the public internet without adding authentication and TLS.
