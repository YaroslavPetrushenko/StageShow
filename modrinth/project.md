# StageShow: поля проекта на Modrinth

- Project type: Plugin
- Name / slug: StageShow / stageshow
- Summary: Spotlights, lamps, video projectors and music speakers. Drop files in a folder and the resource pack builds itself.
- Categories: Decoration, Utility
- Environment: Server
- Loaders: Paper, Spigot, Bukkit
- Game versions: 1.21, 1.21.1, 1.21.3–1.21.11, 26.1.1, 26.1.2, 26.2, 26.3 (запуск 1.0.1 проверен на Paper)
- Version: 1.0.1 (Release), файл `StageShow-1.0.1.jar`, changelog из `changelog-1.0.1.md`
- Icon: `icon.png`, Description: `description.md`

## Зависимости (проверены по коду и plugin.yml)

Плагинных зависимостей в `plugin.yml` нет (ни `depend`, ни `softdepend`), в Modrinth зависимости не добавлять.

Но есть внешние требования, их обязательно написать в описании (уже написаны):

| Что | Зачем |
|---|---|
| **ffmpeg** на сервере | конвертация музыки и видео (`MediaLibrary.java`) |
| Открытый порт `pack.port` (8765) и `pack.host` | встроенный веб-сервер раздаёт ресурспак и страницу загрузки |
| Paper 1.21+ | используются display-сущности и `org.joml` |

Совместимость с защитой территорий: перед установкой блоков плагин шлёт обычное событие постройки, поэтому Towny, WorldGuard и подобные его учитывают. Это не зависимость, их можно упомянуть как «works with».
