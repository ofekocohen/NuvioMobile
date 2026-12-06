# Nuvio Mobile <-> Nuvio TV Remote — Live Dual-Emulator E2E Evidence

End-to-end verification run between **NuvioMobile** (`Medium_Phone`, API 36, `10.0.2.16`) and **NuvioTV** (`Nuvio_TV`, API 36 Android TV, `10.0.2.17`) connected over Android Emulator `WiFiPacketStream` (`netsimd` shared Wi-Fi L2 + mDNS multicast).

## Verified Live E2E Flows
1. **mDNS Advertisement & Zero-Touch Auto-Pairing**: `TvRemoteMdnsAdvertiser` (`_nuvio-remote._tcp`, port `41820`, profile-scoped) discovered by `TvRemoteDiscovery.Android` and cryptographically auto-paired in ~616 ms (`Auto-paired with NuvioTV host=10.0.2.17:41820 profile=2`).
2. **Disconnect & Re-Link**: Unlinked cleanly from Mobile (`Paired remote clients updated count=0`), displayed discovered TV under *Available TVs on your Wi-Fi*, and re-paired via the `Link` button (`count=1`).
3. **Direct Stream Casting**: Selected a 1080p stream on Mobile with *Cast Play taps to TV* enabled -> TV received `PLAY_STREAM` (`direct=true`) and launched directly into the player.
4. **Live Playback Controls & Engine Switching**: Exercised Pause/Play, `+10s` seek, timeline scrubber seek (`SEEK_TO`), remote player engine switch (`ExoPlayer` -> `Libmpv` via `SWITCH_PLAYER_ENGINE`), and TV Stream Info HUD toggle (`SHOW_STREAM_INFO`).
5. **Subtitles & Sync Controls**: Adjusted subtitle timing offset (`+500ms`, `+100ms` -> `+600 ms` / `+0.6s`, Reset) and opened the live searchable subtitle picker populated from TV's embedded tracks.

## Screen Recordings (MP4)
- **Full Synchronized Side-by-Side Demo — Mobile + TV Reacting Live (71s, 2.17 MB)**
  - [Full Side-by-Side Demo (nuvio_remote_side_by_side_e2e.mp4)](videos/nuvio_remote_side_by_side_e2e.mp4)
  - Timeline: tap green `TV` pill -> show linked TV & Auto-Cast ON -> open *Inception* on Mobile -> Cast to TV -> scrub seekbar (`39:10`, `1:24:32`) reflected immediately on TV -> adjust Subtitle Timing Offset (`+500ms`, `+1s`, `-500ms`, `Reset`) shifting live Hebrew subtitles on TV.
  - ![Side-by-Side Live Preview](screenshots/00_side_by_side_sync_preview.png)
- **Individual Device Captures (MP4)**
  - **Part 1 — Disconnect, Re-link, Stream Pick & Cast Handoff**: [Mobile](videos/e2e_mobile_part1.mp4) | [TV](videos/e2e_tv_part1.mp4)
  - **Part 2 — Subtitle Offset/Picker, Switch Player Engine (MPV), Stream Info HUD & Live Playback Controls**: [Mobile](videos/e2e_mobile_part2.mp4) | [TV](videos/e2e_tv_part2.mp4)

## Screenshots

| Flow | Screenshot |
| --- | --- |
| Auto-paired floating `TV` pill on Mobile Home | ![Mobile Home Paired](screenshots/01_mobile_home_paired.png) |
| Paired TV Remote Sheet (Idle / Ready) | ![Mobile Remote Idle](screenshots/02_mobile_remote_idle.png) |
| Unlinked state + Discovered TV on LAN (`Link`) | ![Mobile Unlinked](screenshots/03_mobile_unlinked.png) |
| Stream selection on Mobile with `TV` paired | ![Mobile Streams](screenshots/03b_mobile_streams.png) |
| TV receiving direct `PLAY_STREAM` cast | ![TV Cast Launch](screenshots/04_tv_playing.png) |
| Subtitle timing offset synced live (`+600 ms`) | ![Mobile Sub Offset](screenshots/06b_mobile_sub_offset.png) |
| Searchable subtitle picker synced from TV | ![Mobile Sub Picker](screenshots/06c_mobile_sub_picker.png) |
| Display & Info controls (Aspect / Engine / Stream Info) | ![Mobile Display & Info](screenshots/07_mobile_display_info.png) |
| TV Stream Info HUD triggered from Mobile (Libmpv) | ![TV Stream Info](screenshots/09_tv_stream_info.png) |
| Mobile Now Playing live synced + Episodes | ![Mobile Live Playing](screenshots/10_mobile_live_playing.png) |
| Live 1080p HEVC TV playback with Hebrew subtitles | ![TV Clean Playback](screenshots/11_tv_clean_playback.png) |
