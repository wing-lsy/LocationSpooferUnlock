# LocationSpooferUnlock

LSPosed module for LocationSpoofer 3.3.0 (`com.vincenthzr.locationspoofer`).

## Features

- Local membership override until 2099
- Call quota display and local limit override
- Disables the in-app update coordinator
- Shows `Unlock by Wing` on launch

## Module package

`com.wing.locationspooferunlock`

## Source layout

- `src/com/wing/locationspooferunlock/LocationSpooferUnlock.java`
- `res/values/strings.xml`
- `res/values/arrays.xml`
- `assets/xposed_init`
- `AndroidManifest.xml`

## Install

1. Install the release APK.
2. Enable the module in LSPosed.
3. Scope it to `com.vincenthzr.locationspoofer`.
4. Force-stop LocationSpoofer and reopen it.
