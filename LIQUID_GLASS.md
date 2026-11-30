# App-wide Liquid Glass

## Scope
The existing Glass UI preference (enabled by default) now styles production buttons, text/outlined/tonal buttons, icon actions, search/input fields, cards, list rows, filter chips, category chips, sliders, switches, pop-up menus, tool screens, app bars, navigation rail, mini-player, dialogs, sheets and floating notices. Feed video cards also use the same rounded optical finish. This is a shared component migration, not static screenshot art or a Home-only overlay. Existing click handlers, state, accessibility semantics and Material focus/ripple/disabled behavior are retained.

The same appearance setting controls the entire system; switching it off keeps standard Material control rendering. Theme colours, user accent and readable text remain in use in both light and dark modes. Music and Downloads do not gain permanent explanations or extra rows of actions.

## Rendering policy
- Floating page/chrome backdrops may use GPU blur on supported Android 12+ devices. Cross-window blur is best-effort and can be disabled by the OS.
- Scrolling cards/controls inside captured content use a static frosted fill, reflected-light gradient and hairline optical edge. They never capture/blur themselves (avoids feedback and recursive rendering).
- Static controls no longer allocate a separate backdrop-capture GraphicsLayer per glass modifier; only real backdrop-blurring surfaces need that extra capture layer. Normal rounded clipping still uses Compose's rendering infrastructure.
- Low-memory and reduced-motion mode retain glass styling but disable expensive backdrop recording/blur. No animated decorative wallpaper, sensor-driven parallax, shader download or additional dependency is introduced.
- Opaque-enough tint and contrast-preserving foreground colours take priority over transparency. Inputs retain visible focus/error outlines; destructive actions and selected controls retain their distinct state.

## Deliberate boundaries
“Everything glass” refers to Orvixa's UI, not transforming video pixels, thumbnails, developer portraits, subtitles, the Google login WebView, keyboards, Android permission/install/file-picker windows or other apps. Video/Shorts overlays already have smoked glass controls; their media surface must remain unblurred. The teleprompter's reading canvas and controls retain high-contrast black/white readability instead of washing out the script. Standard system/application accessibility behavior is not replaced by a custom renderer.

## Validation
The release pipeline keeps strict dependency verification, unit/lint checks, API30/API34 regression tests, visual contracts and signed-v108 upgrade/restart checks. LiquidGlassGateTest checks actual enabled/disabled controls, editable input, selection, menu/dialog/sheet actions, 48dp touch targets, light/dark/large-font layouts and the lightweight fallback. Screenshots are emitted for human review. Existing visual goldens are never automatically accepted; any intentional golden change must be visually reviewed first. A successful emulator run is not a physical-phone performance benchmark.

## Intentional visual baseline review
The AMOLED/glass golden was manually compared with the candidate from run 46364057978 (PR1 image comment 7270627826). The newly rounded feed card, optical edge, 48dp menu target and subtle ambient backdrop are intended changes under the user's app-wide redesign request. Text, metadata, media aspect ratio and navigation clearance remain legible. Only `amoled-glass.png` is replaced; light, dark-large-font, landscape, tablet and compact baseline files and the 1%/channel-delta comparison thresholds are unchanged. Dialog and sheet candidates (7270634755 and 7270635960) were also reviewed after the sheet translation fix. This is a human-reviewed update, not automatic baseline acceptance.
