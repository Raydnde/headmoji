# Headmoji

Custom emojis for Minecraft servers. No resource pack, no client mod: vanilla players just see them.

![Emojis and tab completion in chat](docs/chat.png)

Type `:smile:` in chat, `/msg` or `/me` and everybody sees a smiley. With `<emoji:smile>` the server can also put it into the tab list, scoreboards, titles, action bars, boss bars, holograms and menu titles.

## Features

- **135 emojis in 6 packs** to start with: faces, hearts, creatures, symbols, items and effects
- **Tab completion everywhere**: in chat and in every command that takes text. Commands also show a picture of the emoji
- **Player heads**: `:PlayerName:` becomes the head of a player who is online
- **Your own emojis** from any head texture or any sprite of the game, added in game or in a file
- **Menus** to pick, search and favourite emojis, and to manage packs
- **Restricted packs** with a permission each, for ranks for example
- **Limits** per message and per time
- **Readable for everything else**: logs, Discord bridges and other plugins see `:smile:`
- **All messages** can be changed or translated in `config.yml`

## Install

| Server | Minecraft | File |
| --- | --- | --- |
| Paper, Folia and forks | 1.21.11 and newer | `headmoji-paper-….jar` |
| Fabric | 1.21.11 | `headmoji-fabric-mc1.21.11-….jar` |
| Fabric | 26.1 to 26.3 | `headmoji-fabric-mc26.1-26.3-….jar` |
| Fabric | 26.4 and newer | `headmoji-fabric-mc26.4-….jar` |

Put the file into `plugins` (Paper, Folia) or `mods` (Fabric, needs [Fabric API](https://modrinth.com/mod/fabric-api)) and restart. Only the server needs it.

Tested on Paper and Fabric 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1, and on Folia 1.21.11, 26.1.2, 26.2 and 26.3.

Releases are built and signed on GitHub. To check that a file really comes from this source: `gh attestation verify <file> --repo Raydnde/headmoji`

## Use

| Where | Write |
| --- | --- |
| Chat, `/msg`, `/me`, … | `:smile:` or `:PlayerName:` |
| Any other text of the server: scoreboards, titles, tab list, holograms, configs of other plugins | `<emoji:smile>` or `<emoji:@PlayerName>` |
| PlaceholderAPI (Paper) | `%headmoji_smile%`, `%headmoji_player:me%`, `%headmoji_player:PlayerName%` |

For example:

```
/title @a title "<emoji:star> Welcome!"
```

Players cannot use `<emoji:…>` to get around locked packs, whether in chat, in commands or in an anvil. Two things can still let them: creative mode, where anyone can make items with any name, and chat plugins or mods that send messages in their own way.

## Commands

| Command | What it does |
| --- | --- |
| `/emoji` | Pick an emoji. Click sends it, right-click makes it a favourite |
| `/emoji fav` | Your favourites |
| `/emoji search <text>` | Search |
| `/headmoji` | Manage packs. Shift-click a pack for its settings |
| `/headmoji browse` | Install, update and remove packs. An update removes no emojis; uninstall a pack first to start over |
| `/headmoji create <name>` | New pack |
| `/headmoji add <pack> <code> <texture>` | New emoji |
| `/headmoji remove <pack> <code>` | Delete an emoji |
| `/headmoji hat <pack> <code> <true/false>` | Show or hide the overlay layer of a head |
| `/headmoji delete <pack>` | Delete a pack |
| `/headmoji list` | Show all emojis |
| `/headmoji reload` | Load changed files |

## Permissions

| Permission | Default | Allows |
| --- | --- | --- |
| `headmoji.use` | everyone | Emojis in chat and `/emoji` |
| `headmoji.admin` | operators | `/headmoji` and every pack |
| `headmoji.bypass.limits` | operators | No limits |
| `headmoji.pack.<id>` | nobody | One restricted pack |

On Fabric these work with LuckPerms and other mods that use the Fabric Permissions API.

## Your own emojis

A pack is a file in `plugins/Headmoji/packs` (Paper) or `config/headmoji/packs` (Fabric). The file name is the id of the pack. Changes made in game rewrite the file, without its comments.

```yaml
name: My Pack
description: Shown in the menu
icon: item/diamond
version: 1          # for updates in /headmoji browse
order: 10           # lower comes first in the menu, 100 if left out
restricted: false   # true: needs headmoji.pack.<id>
hidden: false       # true: only for admins
emojis:
  gem: item/diamond
  boop: a0d507913df281957e7b037cf1050f3432d25a57a3d7df1a64e5d64ffdcf802e
  flat:
    texture: a0d507913df281957e7b037cf1050f3432d25a57a3d7df1a64e5d64ffdcf802e
    hat: false      # without the overlay layer
```

A texture is one of these:

- a **head**: the texture hash, a `textures.minecraft.net` link or the Base64 value that head websites show
- a **sprite of the game**: `item/…`, `block/…`, `gui/…` or `atlas:sprite`

To draw your own, put an 8×8 picture on the face of a skin, upload it to [MineSkin](https://mineskin.org) and use the texture hash.

### Share packs

Put pack files and an `index.json` on any web server and set its address as `browser.index` in `config.yml`. The packs then show up in `/headmoji browse`.

```json
{"packs": [{"id": "my_pack", "name": "My Pack", "description": "…", "version": 1, "emojis": 3, "icon": "item/diamond", "file": "my_pack.yml"}]}
```

## Good to know

- Players need Minecraft 1.21.9 or newer. Older clients (through ViaVersion) and Bedrock players (through Geyser) do not see the emojis.
- Signed messages stay signed: from 26.1 on, clients do not mark a message as "modified by the server" because of its emojis. Clients on 1.21.11 do, there is no way around it.
- The pictures of heads load right after joining, so nobody sees a default skin first. This covers up to 400 heads per player; more than that load when they first appear.
- On Paper, nobody can complete or use the head of a player who is hidden from them, as vanish plugins do. Fabric has no common way to vanish, so set `chat.player-heads` to `false` there if you use such a mod.
- Item names, lore and signs do not show emojis.
- Chat plugins that send their own messages may leave `:smile:` as text. Add their commands under `chat.commands`, or use the placeholders.
- In a Fabric singleplayer world only chat shows emojis.

## Build

Needs Java 25. The files end up in `build/libs`.

```
./gradlew dist
```

`core` holds everything that is the same on all servers, `paper` and `fabric` the rest. `tools/art.txt` has the drawings of the emojis.

## Licence

[AGPL-3.0-or-later](LICENSE). The libraries inside the Fabric files are listed in [THIRD-PARTY.txt](THIRD-PARTY.txt).

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.

## Want something changed?

If you want any changes, fork it and use your agent, or a free agent like [opencode](https://opencode.ai), to make them!
