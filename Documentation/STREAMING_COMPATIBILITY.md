# Streaming compatibility

Status as of December 23, 2026. Services have not been systematically tested on the Switch. Netflix played with occasional stuttering. “Reported” means another user reported their results publicly; “unverified” means no evidence was available.

## Conditions

- **Widevine:** Only L3 is reported. Services commonly limit playback resolution, often to SD. DMC TV OS does not circumvent DRM.
- **Certification:** The Switch is not a Google-certified device. Play Store may hide apps, and apps requiring strict Play Integrity checks may refuse to launch. DMC TV OS does not bypass this.
- **HDCP:** The report lists “HDCP None”. Some services may block HDMI output.
- **Tablet apps:** Not all tablet apps are fully controller-compatible. A USB mouse may help in docked mode.
- **Source:** [LineageOS issue 1329](https://github.com/LineageOS/issues/issues/1329) (nx_tab, LineageOS 22.2, Switch OLED, without root).

## Services

Package names were checked against the German Google Play Store when the original documentation was prepared.

| Service | In Play Store | Playback on Switch | Browser alternative |
| --- | --- | --- | --- |
| Netflix | Yes | Reported smooth, L3 | netflix.com (unverified) |
| Prime Video | Yes | Reported smooth, L3 | primevideo.com (unverified) |
| YouTube | Yes | Reported smooth | youtube.com |
| Twitch | Yes | Reported smooth | twitch.tv |
| Crunchyroll | Yes | Reported stuttering, then fixed by a new SD scheduler. The fix was merged on December 14, 2026; the package is from December 20, 2026 | crunchyroll.com (page loads in emulator; playback untested) |
| Disney+ | Yes | Unverified | disneyplus.com (unverified) |
| HBO Max | Yes | Unverified | hbomax.com (unverified) |
| Apple TV | Yes | Unverified | tv.apple.com (unverified) |
| Paramount+ | Yes | Unverified | paramountplus.com (unverified) |
| Joyn | Yes | Unverified | joyn.de (unverified) |
| RTL+ | Yes | Unverified | plus.rtl.de (unverified) |
| ARD Mediathek | Yes | Unverified | ardmediathek.de (page loads in emulator) |
| ZDFmediathek | Yes | Unverified | zdf.de (page loads in emulator) |
| Spotify | Yes | Unverified | open.spotify.com (unverified) |
| YouTube Music | Yes | Unverified | music.youtube.com (unverified) |
| Kodi, VLC, Plex, Jellyfin | Yes | Unverified | — |

Sign-in, audio, resolution, controller navigation and docked operation remain unverified across all services.
