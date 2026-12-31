# DMC Remote

Control DMC TV OS using your smartphone browser. The web server runs directly on DMC TV OS, without a PC, cloud service or internet connection.

## Pairing

1. Connect the smartphone and Switch to the same Wi-Fi network.
2. On the TV, open Settings → Smartphone remote control (Einstellungen → Smartphone-Fernbedienung).
3. Scan the QR code using your camera. The code includes pairing information. Alternatively, open `http://<IP>:8080` or `http://dmctv.local:8080` and enter the six-digit code.

**iPhone and iPad:** open the address in Safari → Share → Add to Home Screen. Launch from the home screen and pair there, as iOS separates Safari and home-screen app data.

**Android:** Chrome → menu ⋮ → Add to Home Screen. Without HTTPS, Chrome opens it as a regular page. For full-screen operation, install `http://<IP>:8080/DMC-Remote.apk`. The app discovers the TV automatically and uses the phone's volume buttons.

## Controls

| Area | Action |
| --- | --- |
| D-pad | Directional navigation and OK; hold to repeat |
| Touchpad | One finger moves, tap clicks, two fingers scroll, two-finger tap right-clicks; right edge scrolls |
| Apps | Launch installed apps |
| Keyboard | Text input; turns red when a TV text field is active |
| Power | Standby, wake, shutdown with confirmation |

The connected device appears at the top. Orange TESTUMGEBUNG (“test environment”) indicates an Android emulator on PC; otherwise the Switch device name appears.

## Technical details

- Inputs use the Android accessibility service “DMC Power-Menü und Fernbedienung”: system buttons, gestures and text input through official APIs. Android launches it on boot. It does not read screen content.
- HTTP and WebSocket on port 8080 (up to 8085 if occupied), IPv4 only. Source: `Source/Launcher/src/main/java/de/dmc/tvos/remote`.
- Playback controls are sent to DMC Player and DMC Stream, or to the active Android media session.

## Security

- Connections are restricted to private networks. External websites and hostnames are rejected. Do not forward ports.
- Pairing codes are valid while shown on the TV and for up to another five minutes. Five incorrect attempts trigger a new code and a lockout starting at 30 seconds.
- Only a hash of paired devices is stored. Removing a device disconnects it immediately.
- Fixed command list; no shell or file access.
- HTTP is not encrypted beyond Wi-Fi protection. Someone already on the Wi-Fi network could intercept traffic. Enter passwords using the controller keyboard instead.

## Limitations

- Right-click is implemented as a long press at the cursor. Android does not allow apps to inject a genuine right mouse click.
- Menu works in DMC TV OS and DMC Stream, not other apps.
- Smartphone editions of streaming apps may not respond to D-pad input; use the touchpad.
- Seeking depends on the active app.
- Vibration is available on Android; iOS limits availability.
- Wake works from standby while connected to power only. After shutdown, Switch V1 requires the RCM loader.
