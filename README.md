# Voice Dialer (MVP)

A secure, invite-only, 1:1 voice calling app for Android using WebRTC.

## Prerequisites

- **Backend**: Node.js v18+, Docker (optional).
- **Android**: Android Studio Hedgehog+, device/emulator with Android 8.0+ (API 26).

## Setup Instructions

### 1. Backend (Signaling Server)

The backend handles WebSocket signaling and basic user presence.

```bash
cd backend
npm install
npm run dev
# Server runs on ws://localhost:8080/ws
```

Or using Docker:
```bash
docker-compose up --build
```

**Note**: For configuring FCM (Push Notifications), place your `service-account.json` in `backend/keys/` and uncomment firebase init in `src/signaling.ts`.

### 2. Android App

1.  Open `android/` folder in Android Studio.
2.  Sync Gradle.
3.  **Important**: Set the Signaling URL in `com.voicedialer.data.SignalingClient.kt`.
    - If using Emulator: `ws://10.0.2.2:8080/ws` (Default)
    - If using real device: Use your computer's local IP (e.g. `ws://192.168.1.5:8080/ws`)
4.  Run the app on two devices/emulators.

## Testing Calls

1.  Launch App on Device A. Copy "My ID" displayed on Home Screen.
2.  Launch App on Device B.
3.  (MVP Hack): Hardcode Device A's ID in `HomeScreen.kt` button callback, or implement the Contact Add flow.
4.  Tap "Call" on Device B.
5.  Device A should receive the call.

## Architecture

- **Signaling**: WebSocket (Node.js)
- **Audio**: WebRTC (Google Library)
- **Database**: Room (Android)
- **Background**: ForegroundService + FCM (Mocked in MVP)
