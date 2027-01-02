# Integrations

Open Settings → Integrations to connect AMuseic with external services.

## Discord Rich Presence (desktop)

Display your current listening activity on Discord:

- Toggle Discord Rich Presence on or off, and choose whether to show activity
  while paused.
- Configure artwork, timestamps, and action buttons, with a live preview card
  in Settings.
- Customize the details line, state line, and artwork tooltip using track
  variables, choose between **Listening** and **Playing** activity types, or
  supply a custom Discord Application ID.

## Last.fm

Scrobble tracks you listen to on AMuseic (desktop and Android) to your Last.fm
profile:

- Enter your Last.fm API key and API secret, then authorize your Last.fm
  session.
- Adjust the scrobble threshold percentage to control when a track is scrobbled.

## ListenBrainz

Submit listens from desktop or Android to ListenBrainz:

- Enter and verify your ListenBrainz user token.
- Adjust the scrobble threshold percentage to control when a listen is
  submitted.

## Apple Music Android Wrapper

Connect AMuseic to the
[Apple Music Android Wrapper](https://github.com/SyngUp/wrapper) to enable
Lossless playback when signed in via Apple Music Web:

- Enable the wrapper integration and enter the wrapper base URL (the default
  service listens on `http://127.0.0.1:12340`).
- AMuseic can also read `AMUSEIC_WRAPPER_URL` (or legacy `AMUSEIC_TEMARI_SERVER`
  / `TEMARI_SERVER`) if the URL field is left blank. See
  [Configuration](../configuration.md).
