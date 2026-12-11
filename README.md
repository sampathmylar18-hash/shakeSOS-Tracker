# ShakeSOS Tracker

An Android emergency app that sends an SOS when you **shake your phone 3 times**. It texts your emergency contact a live-tracking link, and streams your location to a Node.js server so they can follow you on a map. Built for a college hackathon (**1st place**).

<p align="center">
  <img src="images/homepage.jpeg" width="240" alt="App home screen">
  <img src="images/message.jpeg" width="240" alt="SOS message sent to the emergency contact">
  <img src="images/tracking.jpeg" width="240" alt="Live tracking page">
</p>

> **Trying the app:** Android may block installing this app from an APK file because it uses the SMS permission. To run it, open `android-app/` in Android Studio and run it on your phone over USB.

**Live server:** https://shake-server.onrender.com
*(Free-tier hosting, so the first request after a quiet period can take up to a minute while the server wakes up.)*

## How it works

1. **Shake the phone 3 times.** The app reads the accelerometer and triggers when it sees 3 strong shakes within 2 seconds.
2. **A 5-second countdown starts**, with a **CANCEL** button, so an accidental shake doesn't alert anyone.
3. **The app gets your location** (GPS first, last known location as a fallback) and creates a random alert ID.
4. **It texts your emergency contact** a link to the live tracking page plus a Google Maps link.
5. **It keeps streaming your location** to the server every few seconds.
6. **Your contact opens the link** and sees a marker moving on a map, the path travelled, and how long ago it last updated.
7. **Tap "I'M SAFE"** and tracking stops.

## System overview

```mermaid
flowchart LR
    A["Android app<br/>(Java + XML)"] -- "1. SMS with tracking link" --> C["Emergency contact"]
    A -- "2. POST /api/location<br/>every few seconds" --> B["Shake server<br/>(Node.js + Express)"]
    C -- "3. opens track.html?id=..." --> T["Tracking page<br/>(Leaflet map)"]
    T -- "4. GET /api/location/:alertId<br/>every 3 seconds" --> B
```

| Part | Folder | Built with |
|---|---|---|
| **Android app** | `android-app/` | Java, XML layouts, Android Studio, Google Play Services (Fused Location), OkHttp |
| **Server** | `server.js` | Node.js, Express 5, CORS |
| **Tracking page** | `public/track.html` | HTML, JavaScript, Leaflet, OpenStreetMap |

## Android app

- **Shake detection** in `ShakeDetector.java`, using the accelerometer: more than 3 g, 3 shakes within 2 seconds. The thresholds are constants you can tune.
- **False-alarm protection:** a 5-second cancellable countdown and a 15-second cooldown between alerts.
- **Location** with the Fused Location Provider: a fresh high-accuracy fix first, then the last known location. If neither is available, the SMS still goes out and tracking starts.
- **SMS alert** to a saved emergency contact. Set the number on first launch, and long-press the status text to change it. It's stored on the device only.
- **Live tracking:** a location update roughly every 5 seconds, sent to the server with OkHttp, until the user taps **I'M SAFE**.
- **Keeps the screen on** while the app is open, and runs in portrait mode.

**Permissions:** `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` (to get the position), `SEND_SMS` (to alert the contact), and `INTERNET` (to reach the server).

**Requirements:** Android 7.0 (API 24) or newer.

### Running the app

1. Open the `android-app/` folder in **Android Studio** and let Gradle sync.
2. Run it on a **real phone**. Shake detection and SMS need real hardware, so an emulator won't do.
3. Allow the location and SMS permissions, and enter an emergency contact number when asked.
4. Shake the phone 3 times.

The app sends to `https://shake-server.onrender.com`. To use your own server, deploy it and change `SERVER_URL` in `MainActivity.java`.

## Server and tracking page

### API

| Method | Endpoint | Description |
|---|---|---|
| GET | `/` | Health check |
| POST | `/api/location` | Save the latest position. Body: `{ "alertId": "abc123", "lat": 12.9716, "lng": 77.5946 }`. Returns `400` if any field is missing |
| GET | `/api/location/:alertId` | Latest position for an alert: `{ lat, lng, time }`. Returns `404` if the alert doesn't exist |
| GET | `/track.html?id=<alertId>` | Live map page for an alert |

### Running the server locally

```bash
git clone https://github.com/sampathmylar18-hash/shake-server.git
cd shake-server
npm install
npm start
```

It runs on port `3000` (or the `PORT` environment variable if set).

**Try it without the app:** send a test location, then open the tracking page.

macOS / Linux / Git Bash:
```bash
curl -X POST http://localhost:3000/api/location \
  -H "Content-Type: application/json" \
  -d '{"alertId":"test","lat":12.9716,"lng":77.5946}'
```

Windows PowerShell:
```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:3000/api/location `
  -ContentType "application/json" `
  -Body '{"alertId":"test","lat":12.9716,"lng":77.5946}'
```

Then open `http://localhost:3000/track.html?id=test`. Send the request again with different coordinates, and the marker moves within a few seconds.

## Project structure

```
server.js            Express server
package.json
public/
  track.html         live tracking page
android-app/         Android Studio project (Java + XML)
  app/src/main/
    java/com/app/shakesos/
      MainActivity.java      countdown, location, SMS, live tracking
      ShakeDetector.java     accelerometer shake detection
    res/layout/activity_main.xml
    AndroidManifest.xml
```

## Notes

- **Hackathon prototype.** The server keeps locations in memory only, so they're lost when it restarts.
- **No authentication.** Anyone who knows an alert ID can view that location. The app uses a random 8-character ID per alert, which is fine for a demo. A production version would use longer IDs, expiry, and authentication.
- **Slow first request.** Because the free-tier server sleeps when idle, the app uses 60-second network timeouts.

## Author

**Sampath** ([@sampathmylar18-hash](https://github.com/sampathmylar18-hash)), BCA student at CMR University, Bengaluru.
