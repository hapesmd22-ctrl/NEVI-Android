# Security Policy

## Public repository rules

Never commit credentials, API keys, tokens, passwords, signing keys, keystores, private certificates, personal data, or production configuration.

## AI provider integration

Provider credentials must remain on a protected backend. The Android application must call that backend using authenticated, transport-secured requests. A secret embedded in an APK is not secret.

## Permissions and user control

Camera, microphone, screen capture, and background capabilities must be permission-gated, clearly disclosed, and user initiated or explicitly enabled. Consequential actions require clear user confirmation.

## Reporting

Do not publish security-sensitive reports as public issues. Contact the repository owner privately.
