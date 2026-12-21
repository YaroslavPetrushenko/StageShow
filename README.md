# StageShow

A stage plugin for Paper/Arclight 1.21+ (Java 21): spotlights, lamps, projectors with video and audio, and speakers with music.
Installation: place `target/StageShow-1.4.2.jar` in `plugins/`. Build: `mvn package`.

## How it works: "drop in a batch of files and you're done"
1. Drop files into `plugins/StageShow/media/` (you can add a whole batch at once; subfolders are supported):
   - music: mp3, wav, ogg, flac, m4a, aac, opus;
   - video: mp4, mkv, avi, mov, webm, gif.
2. After about 10 seconds, the plugin automatically converts the files (requires **ffmpeg**; on Windows: `winget install ffmpeg`), builds a resource pack with the sounds and textures, and distributes it to players. In-game names match the file names (Latin characters, `_` instead of spaces).
3. Remove a file from the folder and it disappears from the game as well.

## Uploading your own files as a player (without the console)
Players do not need to send files to an admin or access the server's folders:
1. In-game, run `/stage upload` or click **"Upload your own music or video"** in the `/stage` menu.
2. If you are playing on the same PC that hosts the server and have administrator permissions (`stageshow.admin`), `/stage upload` **opens the upload page in your browser automatically** (`uploads.open-browser-local: true`). Otherwise, click the **`[Open upload page]`** link sent in chat and confirm in Minecraft (Yes / Enter). If the link does not open, its text is repeated on the "Link for copying" line — copy it into your browser manually.
3. Drag one or more files onto the page (or select them with the button). Uploads start automatically, with a separate progress indicator for each file.
4. The plugin converts the files automatically. When a track or video is ready, a chat message shows its name — select it in the speaker or projector panel.

Your files: `/stage media` lists the available files, and `/stage delete <name>` deletes one of your files. By default, uploaded files are visible only to their owner and admins (`media.users-visible-to-all: false`).
The link is personal, valid for `uploads.link-minutes` minutes (30 by default) and renewed on every `/stage upload`.
The command with an argument, `/stage upload <link>`, is a separate mode **for a direct file URL only** (`.mp3`, `.mp4`, etc.), for example `https://example.com/track.mp3`. It does not download or open regular web pages or streaming services (YouTube, SoundCloud, VK Video, Rutube, etc.): for a file on your computer, use `/stage upload` **without arguments** and drag the file into the browser.
Upload permission: `stageshow.upload` (enabled for everyone by default; you can grant it only to trusted players). Limits: `uploads.max-file-mb` (200), `uploads.max-files-per-player` (10), and the server accepts 3 uploads concurrently.

One-time admin setup: the same built-in web server that serves the resource pack must be enabled — `pack.enabled: true`, a public `pack.host` (server IP or domain) set in `config.yml`, and `pack.port` (8765) open. Even if `pack.url` points to external hosting for the base pack, the built-in server must still run: it serves per-track packs and the upload page. To check that everything is enabled, run `/stage upload`; if the server is not running, the player sees a clear message.

## Resource pack
The built-in web server serves the pack on `pack.port` (8765). For players who are not on your PC, set `pack.host` in `config.yml` (external IP/domain) and open the port. Alternatively, upload `plugins/StageShow/pack/StageShow.zip` to your own hosting and set `pack.url`.
Textures (metal, lenses, speakers, lamps) are generated in code when the pack is built; lenses and lamps take the selected color.

## Devices
`/stage` opens the menu (where devices are obtained), or use `/stage give <lamp|spotlight|projector|speaker> [player] [amount]`.
Right-click a block to place it. Right-click a device to open its panel (color, brightness, effects, rotation, track/video, volume). Left-click to toggle it on/off, Shift+left-click to pick it up.
- **Lamp** — light (invisible Light blocks) and a glowing model.
- **Spotlight** — a colored particle beam and a pool of light where it points. Effects: static, pulse, strobe, rainbow, sway.
- **Projector** — plays video with audio on a screen. Turn it on to play; turn it off to stop.
- **Speaker** — plays music from the folder: a single track, a playlist or shuffled. Volume controls the hearing radius.

## Screens
Stand and look at the **bottom-left block** of the wall: `/stage screen create <name> <width> <height>` (the screen grows to the right and upward, up to 12x8 maps).
The projector uses the nearest screen (or the one selected in its panel). Without a projector: `/stage play <screen> <video> [loop]`, `/stage stop <screen>`.
Video is rendered on maps (Minecraft palette, ~10 frames per second), so the image is pixelated — that is a game limitation.

## Other commands
`/stage media` lists files, `/stage reload` rescans the folder, `/stage pack [all]` sends the pack, and `/stage list|remove|on|off|color|effect` manage devices.
Permissions: `stageshow.admin` (commands), `stageshow.place` (place/pick up), `stageshow.use` (toggle devices and open panels; enabled for everyone by default).
Only players within range when playback starts can hear the sound (Minecraft cannot seek within a track).

## License

MIT — see [LICENSE](LICENSE).
