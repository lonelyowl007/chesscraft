## This fork

This fork is a more modern, easier-to-use version of ChessCraft. The original plugin was written by Jason Penilla: https://github.com/jpenilla/chesscraft

Compared with the original, this fork adds:

- A `/chess` GUI with Challenge and Leaderboard
- GUI pages for boards, match history, help, and the leaderboard
- An idle/offline timeout, with `/chess extend_time` to add thinking time
- A board queue, with `/chess cancel_queue` to leave the queue

The original README follows.

---

<div align="center">

<img src="resources/knight_stare.png" width=30% height=30% alt="logo"/>

# ChessCraft
![license](https://img.shields.io/github/license/jpenilla/chesscraft) ![release](https://img.shields.io/github/v/release/jpenilla/chesscraft?color=blue&label=version) [![actions](https://github.com/jpenilla/chesscraft/workflows/build/badge.svg?branch=master)](https://github.com/jpenilla/chesscraft/actions)

ChessCraft is a Paper plugin that adds in-world chess matches against other players and chess engines.
With ChessCraft, players can challenge each other to intense chess battles in a Minecraft environment.

</div>

## Features

- In-world chess matches, reminiscent of life-size chess boards.
- Pieces: Supports both custom models through a resource pack (linked below), and using textured player heads for resource pack free use.
- Automatic downloading of the correct Stockfish (chess engine powering ChessCraft) executable for your platform.
- Stores history of paused/incomplete and completed matches
- Export matches in PGN format for external analysis
- Elo rating system for PvP matches with server leaderboard

## Download

Downloads can be obtained from the [releases](https://github.com/jpenilla/chesscraft/releases) section.

<details>
<summary>Development builds</summary>

> Development builds are available at https://jenkins.jpenilla.xyz/job/ChessCraft
</details>

## Installation

To install ChessCraft, simply drop the plugin into your Paper server's `plugins` folder.
The configuration can be adjusted at `plugins/ChessCraft/config.yml`.

By default, ChessCraft will be configured for use with a resource pack containing custom models for chess pieces.
It can be downloaded [here](https://github.com/jpenilla/chesscraft/raw/master/resources/ChessCraft_Resource_Pack.zip). You can either have your players manually install it, or set it as your server resource pack/merge its contents into your existing server resource pack.

Bedrock players do not receive that Java pack. Geyser sends Bedrock packs from its own `packs` folder, for example `plugins/Geyser-Spigot/packs` on Paper. Custom item mappings go in `plugins/Geyser-Spigot/custom_mappings`, and `gameplay.enable-custom-content` must be `true` in Geyser's `config.yml`. A client-side Bedrock pack is not enough. ChessCraft's default pieces are item display entities, and Geyser does not render item displays, so a converted pack still cannot show the board pieces. Bedrock players can still identify a piece by looking at it.

To test the same 3D piece models on Java and Bedrock, set `pieces.mode` to `ARMOR_STAND` in `plugins/ChessCraft/config.yml` and run `/chess reload`. The default stays `DISPLAY_ENTITY`. `ITEM_FRAME` and `PLAYER_HEAD` are unchanged. `ARMOR_STAND` puts each current piece item on an invisible armor stand. Java reads the ChessCraft pack as before. Bedrock can see those stands only after ResourcePackManager converts that pack, Geyser has the mappings, and custom content is enabled.

Install `chesscraft-0.5.7-bedrock-3d.3.jar` and replace the ChessCraft zip in ResourcePackManager's mixer with `ChessCraft_Resource_Pack.zip` from the same release, then run `/rspm reload`. Keep `gameplay.enable-custom-content` true in Geyser. Restart the Geyser process after mappings change. If Floodgate is on the Paper server but Geyser runs as a separate program, copy `ResourcePackManager.jar` into that Geyser `extensions` folder and restart Geyser. On a proxy network, install ResourcePackManager on the proxy too, and copy the same jar into the proxy Geyser `extensions` folder. ResourcePackManager prints that warning when Geyser is external. Converted custom items need that Geyser process to receive the Bedrock pack and mappings. Java still loads the original `custom/chesscraft` atlas textures. This pack and `ARMOR_STAND` size were not retested on a live Java or Bedrock server after restoring those paths.

## Usage

First, you must create a chessboard by standing at the desired location for the southwest corner of the board and using the `/chess create_board <board_name> <facing>` command.

Then, use `/chess` to open the menu and choose Challenge or Leaderboard, or use the `/chess challenge player|cpu` commands to challenge an opponent. That's all! Now you can right-click the pieces to start making moves!

Chess boards will not automatically place or remove blocks from the world (besides the pieces if configured to use block pieces), they will only manage pieces. This is to allow
building your chess board in any way you like. However, the `/chess set_checkerboard` command can be used to automatically place blocks for a standard board.

## Contact

[![Discord](https://img.shields.io/discord/714316281918128163?color=8C9CFE&label=Discord&logo=discord&logoColor=white)](https://discord.gg/86Ekw8H)

For questions and support prefer asking in the Discord linked above before opening an issue.
The [issue tracker](https://github.com/jpenilla/chesscraft/issues) is intended for tracking bugs, feature requests, and etc., not support requests.
