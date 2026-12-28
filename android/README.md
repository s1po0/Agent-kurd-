# Kurd Agent for Android

The APK embeds the Kurd Agent Python API and Kurdish WebView UI, a llama.cpp engine for GGUF models, and the ARM64 Termux bootstrap as a headless local runtime. Hermes/Ollama run inside this APK's private app sandbox; a separate Termux installation, terminal UI, and `RUN_COMMAND` permission are not required. The APK uses Android package ID `com.termux` because Termux binaries have that prefix compiled in; it cannot be installed alongside the official Termux app, and replacing/removing it deletes the embedded runtime data. Minimum Android version is API 26 (Android 8.0); the bundled Hermes runtime requires `arm64-v8a`.

## Build a debug APK

Use JDK 17 and Android SDK 37. CI downloads and SHA-256-verifies both the llama-kotlin AAR and Termux ARM64 bootstrap. To build manually:

```bash
mkdir -p app/libs app/src/main/assets/embedded-termux
curl -fL https://github.com/ThalzeronLabs/llama-kotlin/releases/download/v0.3.0/llama-kotlin-0.3.0.aar -o app/libs/llama-kotlin-0.3.0.aar
echo '5a4af6eeaef31d580adbfb1914b117aff5ff3da79fff4012f70d3c3e4b456d16  app/libs/llama-kotlin-0.3.0.aar' | sha256sum -c
curl -fL 'https://github.com/termux/termux-packages/releases/download/bootstrap-2026.11.15-r1%2Bapt.android-7/bootstrap-aarch64.zip' -o app/src/main/assets/embedded-termux/bootstrap-aarch64.zip
echo '388acf91cc247e7062d80cd8aa791fe72f360515fb78dc54ff45742120facae7  app/src/main/assets/embedded-termux/bootstrap-aarch64.zip' | sha256sum -c
gradle --no-daemon :app:assembleDebug
```

The installable APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. The AAR is downloaded at build time rather than checked into Git. The upstream library is Apache-2.0 licensed and includes its third-party notices in the APK.

A GitHub Actions workflow builds the APK and publishes it as the `Kurd-Agent-Android-APK` artifact on pushes to the project branch or by manual dispatch. From Kurd Agent → Connections, the user can create a personal GitHub App through GitHub's App Manifest flow; no token is pasted and no build-time Client ID is required. The App requests only Contents, Workflows, Actions, and Pull requests read/write permissions (Metadata read is required by GitHub). The user enables **Device Flow** in the new App's settings, installs it and chooses **All repositories** → Save, then completes the GitHub device-login approval. The generated App Client ID and OAuth client secret are stored only in the app's private local settings so short-lived access tokens can refresh; the manifest private key and webhook secret are discarded and never bundled. GitHub actions are limited by the App's granted permissions; commits use feature branches and pull requests are never auto-merged. The existing Arena AI Coding Agent App is separate from the user-created Kurd Agent App.

## Use Hugging Face and offline local AI

In Settings, select **Android Local AI**, search the built-in GGUF catalog or choose a suggested model, then select a `.gguf` file and download it. Public repositories can be searched/downloaded without signing in. For private or gated repositories, create a Hugging Face OAuth App in your account settings and save its public Client ID from Connections; do not paste a Client Secret or access token. Kurd Agent performs the official device authorization and keeps the resulting short-lived access token in app-private storage; it is not sent with ordinary chat requests.

Downloading model weights requires internet and sufficient free storage. Once a GGUF is fully downloaded to the phone, inference runs through llama.cpp on the device; chat does not need the network. Model weights are not included in the APK. Start with a small quantized model and check its size, license, and memory requirements—large models may be too slow or may exceed a phone's available RAM. Only `arm64-v8a` and `x86_64` Android devices are supported by this build.

The existing Ollama and OpenAI-compatible provider choices remain available; Ollama's Hugging Face import flow is separate from Android Local AI.

## Run Hermes locally on the phone

In Settings → Hermes Agent, tap **Install and start the runtime on this phone**. Kurd Agent extracts its embedded Termux ARM64 bootstrap into the app's private data directory, then installs Hermes and Ollama there in the background. It does not open a terminal and does not require a separate Termux app, `RUN_COMMAND` permission, or Termux settings. Settings shows the local runtime health check when Hermes is selected. The first installation needs internet, several GB of free storage, and enough RAM for the model.

The installer adds the signed Hermes **canary** APT channel, installs the official Hermes package and Termux's Ollama package, builds the missing API-server Python dependency in Hermes' bundled environment, downloads `qwen3:1.7b`, configures a local Ollama endpoint, and starts Hermes' API Server on phone loopback. The API key is random and local to this app. This setup has no cloud inference API or paid model key; it needs internet data and several GB of temporary/download storage the first time, and enough phone RAM to run the model. Keep Kurd Agent's ongoing notification enabled so Android is less likely to stop the runtime; Android may still kill background work under memory pressure or battery policies.

Kurd Agent connects to `http://127.0.0.1:8642/v1` and uses Hermes Runs/approval controls. The embedded runtime is isolated in the APK's Android app sandbox, not a container; do not give it access to sensitive shared files. Hermes `approvals.mode: manual` does not mean every generic file write is approval-gated. Pending approvals are surfaced in Kurd Agent where Hermes emits them.

**Troubleshooting and upstream caveat:** The Hermes package channel is canary and upstream package/dependency changes can break setup. The installer includes a workaround for the currently missing API-server dependency. Logs are in the app-private embedded home at `/data/data/com.termux/files/home/.hermes/logs/` (`kurd-agent-runtime.log` and `kurd-agent-gateway.log`); use Android debugging tools to inspect them if setup fails. This workflow has not been validated on a physical phone in this workspace. Never expose the API port outside the device.

## Upgrade-safe signing

For Android to install future APKs over an existing installation, each build must use the same signing keystore and a higher version code. The workflow supports a persistent PKCS#12 keystore through these **repository Actions secrets**: `KURD_AGENT_KEYSTORE_BASE64`, `KURD_AGENT_KEYSTORE_PASSWORD`, and `KURD_AGENT_KEY_ALIAS`. Without them, GitHub's temporary debug key is used, so the APK will not be upgrade-compatible between CI runs. Never commit the private keystore or its password to this repository. Keep a secure backup of the signing key: losing it means users must uninstall before switching keys. After adding the three secrets, any Android-source push triggers a new signed build; the APK is published as a GitHub Actions artifact for 14 days. The workflow does not create or update a GitHub release.

Do not expose a model endpoint or this app's local API to the public internet without adding authentication and TLS.
