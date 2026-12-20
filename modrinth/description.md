# StageShow

Stage equipment for Paper 1.21+: **spotlights, lamps, projectors that play video with sound, and speakers with music**. Drop files into a folder and everything is ready.

## How it works

1. Put music (`mp3, wav, ogg, flac, m4a, aac, opus`) and video (`mp4, mkv, avi, mov, webm, gif`) into `plugins/StageShow/media/`. Subfolders are fine.
2. Within about 10 seconds the plugin converts the files (**ffmpeg required**), builds a resource pack with sounds and textures and sends it to players.
3. Delete a file and it disappears from the game. The in-game name is the file name.

## Devices

- **Lamp**: real light plus a glowing model.
- **Spotlight**: coloured particle beam and a light spot. Effects: static, pulse, strobe, rainbow, sweep.
- **Projector**: plays video with sound on a screen.
- **Speaker**: plays one track, a playlist or shuffle. Volume sets the audible radius.

Place with right-click, open the control panel with right-click on a device (colour, brightness, effects, rotation, track or video, volume). Left-click toggles it, Shift+left-click picks it up.

## Screens

Look at the bottom-left block of a wall and run `/stage screen create <name> <width> <height>` (up to 12x8 maps). Video is drawn on maps at about 10 fps with the Minecraft palette, so the picture is pixelated. This is a limit of the game.

Players can also upload their own media with `/stage upload` (browser page or direct link), with per-player limits.

## Requirements

- Paper **1.21+** (only Paper is tested), Java 21 (26.x servers need Java 25 or newer)
- **ffmpeg** installed on the server (`winget install ffmpeg` on Windows)
- A reachable port for the built-in resource pack server (`pack.port`, default 8765), or your own hosting via `pack.url`. Set `pack.host` to your public IP or domain

## Compatibility

No plugin dependencies. Placing devices and screens goes through the normal block-place check, so land protection plugins such as Towny and WorldGuard are respected.

## Security notes for server owners

- By default **every player can upload files** (permission `stageshow.upload`). On public servers, consider giving it only to trusted players, or set `uploads.enabled: false`.
- The built-in web server uses plain HTTP. Personal upload links expire after 30 minutes.
- The optional admin command `/stage ffmpeg install` downloads a static ffmpeg binary from the [ffmpeg-static GitHub releases](https://github.com/eugeneware/ffmpeg-static/releases/tag/b6.0) and runs it. Nothing is downloaded unless an admin runs this command. The file checksum is not verified. You can install ffmpeg yourself instead.

## Commands and permissions

`/stage` (`/ss`, `/stageshow`): `give`, `screen`, `play`, `stop`, `media`, `reload`, `pack`, `list`, `remove`, `on`, `off`, `color`, `effect`, `upload`.

| Permission | Default |
|---|---|
| `stageshow.admin` | op |
| `stageshow.place` | everyone |
| `stageshow.use` | everyone |
| `stageshow.upload` | everyone |
| `stageshow.screen` | everyone |

## Русское описание

Плагин сцены: прожекторы, лампы, проекторы с видео и звуком, колонки с музыкой. Кидаешь музыку и видео в папку `media`, плагин сам конвертирует их (нужен ffmpeg), собирает ресурспак и рассылает игрокам. Экраны на картах до 12x8, загрузка файлов игроками, панель управления у каждого устройства.
