# FinShield Mobile — On-Device UPI & Multilingual Investment Scam Guard

**FinShield Mobile** is the Android edge-companion to [FinShield (`finshield-project`)](https://github.com/mahesh-kota/finshield-project), built for the **iQOO Builders Cup — India Edition** to intercept UPI QR spoofing, collect-request traps, and multilingual WhatsApp/Telegram investment scams in real time before money leaves a user's account.

## Key Capabilities
- **Dual-Optics Live Scanner (CameraX + ML Kit):** Decodes UPI QR payloads (`upi://pay?...`) and captures live screen/poster text via on-device ML Kit Barcode & Text Recognition.
- **Android Share-Sheet Interception:** Receives forwarded screenshots directly from WhatsApp, Telegram, or Gallery (`ACTION_SEND`) for instant OCR fraud auditing.
- **Hybrid Inference Engine (`MURIL FUSION` + `NPU EDGE`):** Combines the fine-tuned `muril_finshield_final` multilingual classifier with an offline Kotlin edge fallback engine so the app works standalone anywhere without internet or USB tethering.
- **Active Payment Firewall & Trusted VPA Vault:** Context-aware risk fusion (`AudioManager` active-call detection, late-night window checks, and high-value unverified VPA alerts), customizable cooling-off timer, Shielded UPI Pay gatekeeper, local Trusted VPA whitelisting, and persistent audit telemetry log.
- **Multilingual UI & Accessibility Controls:** Instant switching across **English**, **Telugu (`తెలుగు`)**, and **Hindi (`हिन्दी`)**, dynamic text scaling (`0.9x` / `1.0x` / `1.2x`), high-risk haptic alerts, and custom **iQOO Builders Cup** silicon-die visuals.

## Tech Stack
- **Android App:** Kotlin 2.1, Jetpack Compose (Material 3), CameraX 1.4, Google ML Kit (Barcode Scanning & Text Recognition), Retrofit 2 + OkHttp.
- **Inference Backend:** Python, FastAPI, Uvicorn, PyTorch, HuggingFace Transformers (`muril_finshield_final`).

## Hardware Demo Showcase (iQOO Z7s)
| Live OCR Screen Audit | Live CameraX Dual Optics | Safe Verified Merchant (`10/100`) | Safe QR Auto-Fill (`10/100`) |
| :---: | :---: | :---: | :---: |
| ![OCR Audit](docs/screenshots/demo_1.jpg) | ![Dual Optics](docs/screenshots/demo_2.jpg) | ![Safe Merchant](docs/screenshots/demo_3.jpg) | ![Safe QR](docs/screenshots/demo_4.jpg) |

## Quick Start

### 1. Start the FastAPI + MuRIL Backend (Optional — App Also Runs Offline Standalone)
    cd backend
    pip install fastapi uvicorn pydantic torch transformers
    uvicorn app:app --host 0.0.0.0 --port 8000 --reload

### 2. Install APK on Android
    adb reverse tcp:8000 tcp:8000
    adb install -r release/FinShieldMobile-v1.0-debug.apk

## Related Project
- **FinShield Cross-Modal Market Misinformation System:** [github.com/mahesh-kota/finshield-project](https://github.com/mahesh-kota/finshield-project) | [Live Streamlit Dashboard](https://finshield-project-y2shew3jwg2qcjf5yizmx7.streamlit.app)