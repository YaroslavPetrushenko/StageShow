## 1.0.1

**Security fixes for player uploads. Updating is strongly recommended.**

- Fixed: an uploaded file disguised as a video (for example an ffmpeg playlist) could make ffmpeg include other server files in the result. ffmpeg now accepts only real audio and video containers and reads local files only.
- Fixed: hardened `/stage upload <link>` against access to internal networks. The checked address is now the one actually connected to (protection against DNS rebinding), and more private address ranges are blocked.
- Fixed: parallel uploads could bypass the per-player file limit. Each player can now run one upload at a time, and link downloads count towards the global limit of simultaneous uploads.
- Fixed: link downloads now have an overall time limit, and incomplete downloads are rejected.
- Note: link downloads ignore system proxy settings.
