# Casting

AMuseic can cast audio to compatible speakers and TVs on your local network.

## Supported protocols

- **Google Cast (Chromecast)**
- **AirPlay**
- **DLNA / UPnP**

## Connect to a device

1. Click the **Cast** button in the player bar to open **Speakers & TVs**.
2. AMuseic scans your local network for available devices. Click **Refresh** if
   your device does not appear immediately.
3. Select a device to connect and start streaming.

While connected, you can control playback, seek, and adjust device volume or
mute directly from AMuseic. Disconnect from the **Speakers & TVs** picker to
return playback to your computer.

## Continue on iPhone

Move the current song, position and queue to Apple Music on your iPhone.
AMuseic introduces this once after you sign in.

1. Open **Speakers & TVs** and turn on **Continue on iPhone**.
2. On a Mac, click **Add Shortcut** and confirm in the Shortcuts app. iCloud
   syncs it to your iPhone. On Windows and Linux, open the link shown under the
   switch on your iPhone, then paste the address shown below it when asked.
3. Run the shortcut. AMuseic pauses and the iPhone plays from the same position.

Up to 100 songs are moved. If the queue contains a song you uploaded, every song
is looked up in the iPhone's library, so Apple Music songs that are not in your
library are skipped. The shortcut lists the songs it could not find.

While the switch is on, AMuseic listens on port 47811. Anyone on your network who
has the address can read the queue and pause playback, so keep it private.

`scripts/build-handoff-shortcut.py` builds both versions of the shortcut.

## Requirements

- Your computer and the target device must be on the same local network (LAN).
- Local firewall rules must allow device discovery (mDNS / SSDP) and incoming
  connections to AMuseic's local cast audio server.
