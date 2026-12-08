# CX-9 Home

A custom home screen for the aftermarket Android screen in a 2019 Mazda CX-9 (TS10 platform, 1920×720).
It replaces the stock home screen only. TLink, the car settings app and everything else stay installed and open from shortcuts.

## Install on the car screen

1. Connect the screen to your iPhone's Personal Hotspot.
2. On the screen, open Chrome and tap **[Download the latest CX-9 Home](https://github.com/shami-am/cx9-launcher/releases/latest/download/cx9-home.apk)**.
3. Open the downloaded file and allow Chrome to install apps when it asks.
4. Open **CX-9 Home**, tap **Customize**, then under **Setup** tap **Use as home screen** and pick CX-9 Home.

## Go back to the original home screen

Settings → Apps → Default apps → Home app, then pick the original one. Or uninstall CX-9 Home.

## Car health, and Trips & fuel

Both have their own button on the home screen's bottom bar.

- **Car health**: at a glance — coolant, battery, transmission temperature and tyre pressures in large numbers, plus
  three big buttons for **Check engine** (codes, Clear codes), **Service** (schedule, Done) and **More readings**
  (boost, engine oil, intake air, fuel trim, tyre temperatures, odometer). Needs a USB ELM327 OBD adapter (switch on HS-CAN).
  Tyre sensors only start sending after a few minutes of driving; until then the last readings are shown with their time.
  Transmission temperature uses the formula CX-9 owners use with ScanGauge/Torque; the raw value is logged in the adapter window.
  After a tyre rotation, set **Customize → Tyre positions**.
- **Google Maps directions**: under Now playing, a card shows Google Maps' next turn, distance to it, time and
  distance left and arrival time while Maps navigates on this screen (not inside CarPlay). Tap it to open Maps; End stops
  navigation. When not navigating, it offers your saved homes (Trips & fuel → Homes) to start navigation in one tap.
  It uses the same notification access as Now playing.
- **Direction & Qibla**: tap the heading/elevation line under the date. The dial turns with the car (front at the top)
  and shows where the Qibla is; heading comes from GPS while driving and is kept when parked.
- **Trips & fuel**: a trip computer (this drive, and since your last reset) and a fuel log with prices for 91, 95 and 98.
  Distance comes from GPS. Fuel comes from the OBD adapter's engine data and is corrected by your full-tank fill-ups;
  without the adapter it's estimated from your fill-up average.
  Trips keep recording while TLink, Maps or Brave is on screen (you'll see a small "Recording trips" notification).

**When a drive ends:** stops of up to 3 hours stay part of the same drive (fuel, prayer, food), and turning the car off
at one of your saved **Homes** ends it. Save a home from the Trips & fuel page while the car is parked there; you can save
several. **New drive…** starts one yourself, and **Join previous…** merges a drive that was split.

Service history, trips, fill-ups and homes are backed up to `Downloads/CX9 Home/backup.json` and restored after a reinstall.

## Tips

- Hold a shortcut to choose which app it opens.
- Hold Wi-Fi, Hotspot or Bluetooth to open its settings page.
- Hold a fill-up to delete it.
- Tap the adapter status (top right of Car health or Trips & fuel) for details, a log of recent events, and **Reconnect**.
- If the adapter status says **USB didn't wake up · restart the screen**, the screen's USB port didn't come back after sleep mode. Restarting the screen fixes it.
- When Android asks whether CX-9 Home may use the USB adapter, tick **Use by default** (or **Always**) so it doesn't ask again after the car has been off.
