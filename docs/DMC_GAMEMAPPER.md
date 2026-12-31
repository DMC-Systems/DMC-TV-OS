# DMC GameMapper

Control touch-based games with a controller. GameMapper is a system feature available from any app, not a standalone app.

## Quick start

1. Open a game and press **R3 three times** to open the transparent editor.
2. Press Y to add an element. For button elements, press the desired button.
3. Move the element over the game's touch control, save with + and close with B.
4. Press L3 three times to toggle mapping.

| Shortcut | Action |
| --- | --- |
| Press R3 three times | Open or close editor |
| Press L3 three times | Toggle mapping |
| Hold L3 and R3 for two seconds | Profile selection |

L3 and R3 mean pressing the sticks inward. Change buttons, hold time and speed under Settings → Gaming → Shortcuts (Einstellungen → Gaming → Tastenkombinationen).

## Editor

| Action | Nintendo controller | Touch |
| --- | --- | --- |
| Select | L/R | Tap |
| Move | Left stick, D-pad for fine adjustment | Drag |
| Size or radius | Right stick | Red dot or two fingers |
| Properties | A, then directional buttons | Side list |
| Add element | Y | + Element |
| Toolbar | X | Tap |
| Save, undo, close | +, −, B | Toolbar |

DMC Remote supports the editor through D-pad, OK, Back, Menu (toolbar) and touchpad. Enter profile names using the smartphone keyboard.

## Elements

- **Button:** taps or holds while pressed. The displayed size is for orientation; touch occurs at the center.
- **Trigger:** works like a button with adjustable threshold.
- **Analog stick:** starts at the center and drags to the radius. Hold direction on release prevents an aiming stick from losing direction when it springs back; slowly returning to center cancels normally.
- **D-pad:** one shared joystick or four buttons. Splitting into four buttons allows independent placement.
- **Swipe:** adjustable start, end, duration and distance. Each press performs one movement.
- **Camera:** drags while the stick is displaced and repositions at the edge.

The “Nur für diesen Controller” option stores mappings, dead zones and sensitivity separately for the connected controller model.

## Profiles

Manage profiles under Settings → Gaming → Manage profiles (Profile verwalten): create, load, rename, assign app, duplicate, set default, export or delete. Exports are stored in `Downloads/DMC GameMapper`. Imports do not overwrite existing profiles.

An app's assigned profile is loaded on launch. Enable mapping on app launch (Mapping beim Start der App einschalten) to activate it immediately. Mapping stops when leaving the app and resumes on return.

Positions are relative to the image. Elements stay anchored to the edge when aspect ratio changes. Alternatives are available under Profile → For different aspect ratios (Bei anderem Seitenverhältnis).

## Brawl Stars

The included template is **untested**, and positions are estimates. Adjust elements in the editor to match the actual buttons. Check the game's rules before using controller mapping. [This third-party report](https://www.everyeye.it/notizie/giocare-brawl-stars-controller-ps5-ps4-713665.html) describes possible account restrictions; no official statement was identified. GameMapper does not conceal itself or modify the game.

## Limitations

- Touching the screen while mapping holds fingers may cause Android to cancel one input. Release and press the button again.
- While mapping is active, controller buttons do not reach the game; HOME and volume still work. Disable mapping temporarily to type with the controller keyboard.
- Triple-clicking the sticks while mapping is disabled also sends those presses to the app. Avoid assigning crucial actions to L3/R3.
- Joy-Con mouse mode uses the right stick as a cursor and ZR as a click. GameMapper disables this mode during mapping and editing and restores it afterward.
- Maximum ten simultaneous fingers and 48 elements per profile.
- DMC TV OS infers connection type, as Android does not report it. Joy-Con service reports Joy-Cons and Pro Controller alike.
- Unknown controllers may report swapped axes; use Controller Test.
- In-game button visualization costs graphics performance and is disabled by default.
- LineageOS updates remove the touch service; reinstall the add-on in recovery.

## Technical details

Controller → Android (device key layout) → DMC system service → `dmc_touchd` → Linux uinput → Android → game.

DMC TV OS is Android itself; no runtime between Linux and the game, Wayland or X11 is involved. Overlays are system service windows and do not steal game focus.

- Android 15 cancels accessibility touch gestures when a tracked stick moves. A small 10 KB service provides a ten-finger virtual touchscreen.
- The service runs as `nobody` with access to `/dev/uinput`, in the SELinux `su` domain because LineageOS has no dedicated domain. It only accepts connections from the DMC launcher, does not read input, and toggles Joy-Con mouse mode through `persist.vendor.joycond.rsmouse`.
- The service releases all touches when disconnected, switching apps, disconnecting controllers, entering standby or changing resolution.
- Once per resolution, DMC TV OS measures touchscreen orientation using three invisible touches in its own window.
- Source: `Source/Launcher/.../mapper`, `Source/TouchService`, and `Source/TouchTest`.
