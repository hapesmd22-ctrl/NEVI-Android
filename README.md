# NEVI — Android AI Assistant

NEVI is a new, standalone Android AI assistant project. It does not reuse the ALO application's source code, application ID, or signing identity.

## Project status

- Milestone: NEVI-02 Assistant UI (in progress)
- Application ID: `com.nevi.assistant` (provisional until package validation)
- Version: `1.0.0` (versionCode `1`)
- Primary language: Bangla; English support planned
- UI: Kotlin + Jetpack Compose

## Security

This repository is public. Never commit API keys, passwords, signing files, keystores, private certificates, personal data, or production credentials. Use GitHub Actions secrets or a protected backend for sensitive configuration. Do not ship provider secrets inside the APK.

## Build

Open this project in a compatible Android Studio installation, or use the Android CI workflow. The first milestone establishes the app shell and testable foundation; live AI provider connectivity is not configured yet.

## NEVI-02 UI scope

- Dark assistant home with animated orb and preview status
- Bangla chat composer, message bubbles, and automatic scroll to latest message
- Quick prompts and Explore feature cards
- Settings screen and bottom navigation
- Compose UI regression tests for navigation, quick prompts, and message submission
- GitHub Actions pipeline includes debug APK build, unit tests, and emulator UI tests
- Emulator CI explicitly enables software CPU emulation for runners without hardware acceleration

The current chat response is a clearly labeled preview placeholder; no live AI provider is connected yet.

## Roadmap

1. NEVI-01: project foundation, navigation shell, design system, CI
2. NEVI-02: polished assistant interface and interactions
3. NEVI-03: AI chat and secure provider/backend integration
4. NEVI-04: voice input/output
5. NEVI-05: camera and visual context
6. NEVI-06: memory and user-approved automations
7. NEVI-07: privacy, performance, and accessibility
8. NEVI-08: regression verification and release APK
