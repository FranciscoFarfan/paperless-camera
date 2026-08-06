# Paperless Camera

**Author:** Francisco Farfan
**Version:** 1.0

Paperless Camera is a robust Android document scanner designed for seamless integration with **Paperless-ngx**. It combines high-performance edge detection with reliable background processing to ensure your physical documents reach your digital archive with minimal effort.

## 🚀 Key Features

- **Smart Scanning**: Real-time document boundary detection using OpenCV.
- **Auto-Process**: Capture documents and let the app handle cropping, perspective correction, and enhancement automatically.
- **Manual Precision**: Dedicated manual capture mode and gallery picker with a 4-point interactive cropping tool for perfect results.
- **Reliable Uploads**: Integrated with Android's `WorkManager` for background uploads. If the server is offline or connection is lost, it will retry automatically.
- **Cleartext Support**: Configured to work with local server instances (HTTP) and domain-based instances (HTTPS).
- **English/Spanish Support**: Fully localized interface.

## 🛠 Tech Stack

- **Language**: Kotlin
- **Computer Vision**: OpenCV (for edge detection and perspective warp)
- **Camera**: Jetpack CameraX
- **Background Tasks**: WorkManager
- **Networking**: OkHttp 4
- **Persistence**: Jetpack DataStore / Preferences

## ⚙️ Configuration

1. Install the app.
2. Go to **Settings** (Gear icon).
3. Enter your **Paperless-ngx Server URL** (e.g., `http://192.168.1.100:8000`).
4. Enter your **API Token** (found in your Paperless-ngx user settings).
5. Tap **Test Connection** to verify setup.

## 🏗 Build Instructions

- Open the project in **Android Studio (Hedgehog or newer)**.
- Ensure you have the **Android SDK 34** installed.
- The project uses **Gradle Wrapper**, so you can build directly:
  ```bash
  ./gradlew assembleDebug
  ```

---

*Developed by Francisco Farfan  / assisted with AI*
