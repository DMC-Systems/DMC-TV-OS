# Wi-Fi updates

Install new versions from a PC over your home network after a one-time USB setup. Apps, accounts and settings remain intact.

## One-time setup

1. In Android Settings → System → Developer options, enable USB debugging and Rooted debugging temporarily.
2. Connect the Switch via a USB data cable and run SETUP_WLAN_UPDATE.bat on the PC.
3. Approve the trusted PC when prompted; the prompt may appear twice.
4. The Switch restarts. If Hekate appears, select DMC TV OS.
5. Disconnect the cable and disable both debugging options.

If the cable does not work, Android wireless debugging can be used to connect to a trusted PC and run the setup command. The port changes when root mode is enabled; reconnect and repeat setup using the new port.

## Updating

Run UPDATE_WLAN.bat. The Switch must be on and connected to the same network. In standby it is reachable only when connected to power.

The tool compares checksums and transfers changed files only. Rebooting is necessary only when system files change; it then checks everything again.

| Command | Purpose |
| --- | --- |
| python Scripts\wlan_update.py status | Versions, battery and pending changes |
| python Scripts\wlan_update.py update | Install update |
| python Scripts\wlan_update.py update --host 192.168.178.50 | Specify an address |
| python Scripts\wlan_update.py log | Last update result |
| python Scripts\wlan_update.py run "COMMAND" | Root diagnostic command |

Without --host, the tool uses the last address, then dmctv.local, then scans the local network.

## Security

- dmc_updated runs with root privileges, listening on port 8099 for private IPv4 addresses only.
- Requests are signed with System/Configuration/dmc-update.key and bound to a one-time random value. Without the key, the Switch rejects requests.
- **Anyone with the key file and network access has full control of the Switch.** Never share it. If lost, repeat setup over USB.
- Transfers are protected against tampering but are not encrypted.
- Since Launcher 1.3, the service can be disabled under Settings → Updates → Wi-Fi updates (Updates über WLAN).
- It is independent of the launcher, so a broken launcher can also be replaced over Wi-Fi.

## Troubleshooting

| Message | Solution |
| --- | --- |
| Switch not found | Wake it, check Wi-Fi, use the IP address shown in smartphone remote settings with --host |
| Key rejected | Repeat USB setup |
| Connection interrupted | Check wlan_update.py log and status; partial updates are never executed |
| Unreachable after a LineageOS update | The product partition was replaced; install the add-on via recovery or repeat setup |

Emulator test: python Tests\wlan_update_e2e.py emulator-5600 reboot
