/*
 * chesscraft
 *
 * Copyright (c) 2023 Jason Penilla
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package xyz.jpenilla.chesscraft.gui;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.checkerframework.checker.nullness.qual.Nullable;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.ChessPlayer;
import xyz.jpenilla.chesscraft.GameState;
import xyz.jpenilla.chesscraft.data.PVPChallenge;
import xyz.jpenilla.chesscraft.data.TimeControlSettings;
import xyz.jpenilla.chesscraft.data.piece.PieceColor;
import xyz.jpenilla.chesscraft.data.piece.PieceType;
import xyz.jpenilla.chesscraft.match.FloodgateForms;
import xyz.jpenilla.chesscraft.match.MatchActions;
import xyz.jpenilla.chesscraft.util.Permissions;

final class BedrockMenus {
  private static final int PAGE_SIZE = 12;
  private static final int LEADERBOARD_LIMIT = 200;
  private static final TimeControlSettings[] TIME_CONTROLS = {
    new TimeControlSettings(Duration.ofMinutes(1), Duration.ZERO),
    new TimeControlSettings(Duration.ofMinutes(3), Duration.ZERO),
    new TimeControlSettings(Duration.ofMinutes(5), Duration.ZERO),
    new TimeControlSettings(Duration.ofMinutes(10), Duration.ZERO),
    new TimeControlSettings(Duration.ofMinutes(3), Duration.ofSeconds(2)),
    new TimeControlSettings(Duration.ofMinutes(5), Duration.ofSeconds(3)),
    new TimeControlSettings(Duration.ofMinutes(10), Duration.ofSeconds(5)),
    new TimeControlSettings(Duration.ofMinutes(15), Duration.ofSeconds(10))
  };

  private final ChessCraft plugin;
  private final MatchActions matchActions;
  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

  BedrockMenus(final ChessCraft plugin, final MatchActions matchActions) {
    this.plugin = plugin;
    this.matchActions = matchActions;
  }

  boolean openMain(final Player player) {
    try {
      return this.openMainForm(player);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }

  private boolean openMainForm(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    final Session session = this.session(player);
    session.resetFlow();
    session.page = 0;
    final List<String> buttons = new ArrayList<>();
    final List<Runnable> actions = new ArrayList<>();
    buttons.add(this.t("Challenge", "Uitdagen"));
    actions.add(() -> this.openChallenge(player));
    buttons.add(this.t("Leaderboard", "Ranglijst"));
    actions.add(() -> this.openLeaderboard(player));
    final StringBuilder content = new StringBuilder(this.t("Choose what you want to do.", "Kies wat je wilt doen."));
    final @Nullable PVPChallenge incoming = this.matchActions.incomingChallenge(player);
    if (incoming != null) {
      content.append('\n').append(this.t("From ", "Van ")).append(incoming.challenger().getName())
        .append('\n').append(this.t("Board: ", "Bord: ")).append(incoming.board().name())
        .append('\n').append(this.t("They play as ", "Die speelt met "))
        .append(incoming.challengerColor().name().equals("WHITE") ? this.t("white", "wit") : this.t("black", "zwart"));
      buttons.add(this.t("Accept Challenge", "Uitdaging accepteren"));
      actions.add(() -> this.matchActions.accept(player));
      buttons.add(this.t("Decline Challenge", "Uitdaging weigeren"));
      actions.add(() -> this.matchActions.deny(player));
    }
    final @Nullable PVPChallenge outgoing = this.matchActions.outgoingChallenge(player);
    if (outgoing != null) {
      content.append('\n').append(this.t("Waiting for ", "Wachten op ")).append(outgoing.player().getName())
        .append(". ").append(this.t("Expires in 30 seconds.", "Verloopt over 30 seconden."));
    }
    if (this.matchActions.playerBoard(player) != null) {
      buttons.add(this.t("Current Match", "Huidige partij"));
      actions.add(() -> this.openMatch(player));
    }
    buttons.add(this.t("Paused Matches", "Gepauzeerde partijen"));
    actions.add(() -> this.openPaused(player));
    buttons.add(this.t("Match History", "Partijgeschiedenis"));
    actions.add(() -> this.openHistory(player));
    buttons.add(this.t("Boards", "Borden"));
    actions.add(() -> this.openBoards(player));
    buttons.add(this.t("Help", "Help"));
    actions.add(() -> this.openHelp(player));
    if (player.hasPermission(Permissions.COMMAND_LANGUAGE)) {
      buttons.add(this.t("Language", "Taal"));
      actions.add(() -> this.openLanguage(player));
    }
    if (player.hasPermission(Permissions.COMMAND_SET_HOLOGRAM)) {
      buttons.add(this.t("Move Hologram", "Hologram verplaatsen"));
      actions.add(() -> this.openHologramBoards(player));
    }
    return this.send(
      player,
      "ChessCraft",
      content.toString(),
      buttons,
      actions
    );
  }

  boolean openLeaderboard(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    this.plugin.database().queryLeaderboard(LEADERBOARD_LIMIT).thenCompose(rows -> {
      final List<CompletableFuture<LeaderboardEntry>> futures = new ArrayList<>();
      for (int i = 0; i < rows.size(); i++) {
        final int rank = i + 1;
        final UUID uuid = rows.get(i).first();
        final int rating = rows.get(i).second();
        futures.add(this.plugin.database().queryPlayer(uuid).thenCombine(
          this.plugin.database().onlineOrCachedPlayer(uuid),
          (cached, named) -> new LeaderboardEntry(
            rank,
            plain(named.displayName()),
            cached.map(ChessPlayer.CachedPlayer::rating).orElse(rating),
            cached.map(ChessPlayer.CachedPlayer::peakRating).orElse(rating),
            cached.map(ChessPlayer.CachedPlayer::ratedMatches).orElse(0)
          )
        ));
      }
      return futures.isEmpty()
        ? CompletableFuture.completedFuture(List.<LeaderboardEntry>of())
        : CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
          .thenApply(ignored -> futures.stream().map(CompletableFuture::join).toList());
    }).thenAcceptAsync(entries -> {
      if (!player.isOnline()) {
        return;
      }
      this.session(player).leaderboard = entries;
      if (!this.renderLeaderboard(player)) {
        player.sendMessage(Component.text(this.t("Could not open the leaderboard form. Use /chess leaderboard again.", "Het ranglijstformulier kon niet worden geopend. Gebruik /chess leaderboard opnieuw."), NamedTextColor.RED));
      }
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin)).exceptionally(error -> {
      this.plugin.getLogger().log(Level.WARNING, "Failed to load leaderboard", error);
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        if (player.isOnline()) {
          player.sendMessage(Component.text(this.t("Could not load the leaderboard.", "De ranglijst kon niet worden geladen."), NamedTextColor.RED));
          this.openMain(player);
        }
      });
      return null;
    });
    return true;
  }

  boolean openHistory(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    this.plugin.database().queryCompleteMatches(player.getUniqueId()).thenAcceptAsync(matches -> {
      if (!player.isOnline()) {
        return;
      }
      this.session(player).history = matches;
      this.session(player).page = 0;
      if (!this.renderHistory(player)) {
        player.sendMessage(Component.text(this.t("Could not open the match history form. Use /chess match_history again.", "Het partijgeschiedenisformulier kon niet worden geopend. Gebruik /chess match_history opnieuw."), NamedTextColor.RED));
      }
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin)).exceptionally(error -> {
      this.plugin.getLogger().log(Level.WARNING, "Failed to load match history", error);
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        if (player.isOnline()) {
          player.sendMessage(this.plugin.config().messages().noCompleteMatches());
          this.openMain(player);
        }
      });
      return null;
    });
    return true;
  }

  boolean openPaused(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    this.plugin.database().queryIncompleteMatches(player.getUniqueId()).thenAcceptAsync(matches -> {
      if (!player.isOnline()) {
        return;
      }
      this.session(player).paused = matches;
      this.session(player).page = 0;
      if (!this.renderPaused(player)) {
        player.sendMessage(Component.text(this.t("Could not open the paused matches form. Use /chess paused_matches again.", "Het formulier voor gepauzeerde partijen kon niet worden geopend. Gebruik /chess paused_matches opnieuw."), NamedTextColor.RED));
      }
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin)).exceptionally(error -> {
      this.plugin.getLogger().log(Level.WARNING, "Failed to load paused matches", error);
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        if (player.isOnline()) {
          player.sendMessage(this.plugin.config().messages().noPausedMatches());
          this.openMain(player);
        }
      });
      return null;
    });
    return true;
  }

  boolean openBoards(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    this.session(player).page = 0;
    return this.renderBoards(player);
  }

  boolean openHelp(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    final String content = String.join("\n",
      "/chess — " + this.t("Open this menu.", "Open dit menu."),
      this.t("Challenge", "Uitdagen") + " — " + this.t("Play vs CPU or challenge a player.", "Speel tegen de computer of daag een speler uit."),
      "/chess accept — " + this.t("Accept an incoming challenge.", "Accepteer een binnenkomende uitdaging."),
      "/chess deny — " + this.t("Decline an incoming challenge.", "Weiger een binnenkomende uitdaging."),
      "/chess forfeit — " + this.t("Resign your current match.", "Geef je huidige partij op."),
      "/chess pause_match — " + this.t("Pause vs CPU, or propose a pause.", "Pauzeer tegen de computer, of stel een pauze voor."),
      "/chess accept_pause — " + this.t("Accept a pause proposal.", "Accepteer een voorgestelde pauze."),
      "/chess show_legal_moves — " + this.t("Toggle highlighted legal moves.", "Zet de markering van geldige zetten aan of uit."),
      "/chess next_promotion — " + this.t("Choose the next promotion piece.", "Kies het stuk voor je volgende promotie."),
      "/chess extend_time — " + this.t("Add thinking time while near the board.", "Krijg extra bedenktijd als je bij het bord staat."),
      "/chess cancel_queue — " + this.t("Leave the board queue.", "Verlaat de wachtrij van het bord."),
      "/chess match_history — " + this.t("Open your match history.", "Open je partijgeschiedenis."),
      this.t("Leaderboard", "Ranglijst") + " — " + this.t("Open the rankings from /chess.", "Open de ranglijst vanuit /chess."),
      "/chess return_after_match — " + this.t("After a duel, return to where you were standing.", "Ga na een duel terug naar waar je stond."),
      "/chess stay_after_match — " + this.t("After a duel, stay where you are.", "Blijf na een duel staan waar je bent."),
      "/chess language — " + this.t("Switch ChessCraft between English and Dutch.", "Zet ChessCraft op Engels of Nederlands."),
      this.t("Chat move", "Zet in de chat") + " — " + this.t("During your turn, type a move such as h4h5, h4-h5, or h4 h5.", "Typ tijdens jouw beurt een zet zoals h4h5, h4-h5 of h4 h5."),
      "/chess look_and_click — " + this.t("Turn look-and-click moves on or off.", "Zet kijken-en-klikken voor zetten aan of uit.")
    );
    return this.send(
      player,
      this.t("Help", "Help"),
      content,
      List.of(this.t("Back", "Terug")),
      List.of(() -> this.openMain(player))
    );
  }

  boolean openHologramBoards(final Player player) {
    if (!FloodgateForms.isBedrock(player.getUniqueId())) {
      return false;
    }
    this.session(player).page = 0;
    return this.renderHologramBoards(player);
  }

  private void openChallenge(final Player player) {
    final List<String> buttons = new ArrayList<>();
    final List<Runnable> actions = new ArrayList<>();
    if (player.hasPermission(Permissions.COMMAND_CHALLENGE_CPU)) {
      buttons.add(this.t("Play vs CPU", "Speel tegen de computer"));
      actions.add(() -> {
        if (this.plugin.boardManager().inGame(player)) {
          player.sendMessage(this.plugin.config().messages().alreadyInGame());
          this.openChallenge(player);
          return;
        }
        final Session session = this.session(player);
        session.resetFlow();
        session.mode = Mode.CPU;
        this.openBoardSelect(player);
      });
    }
    if (player.hasPermission(Permissions.COMMAND_CHALLENGE_PLAYER)) {
      buttons.add(this.t("Challenge a Player", "Daag een speler uit"));
      actions.add(() -> {
        final Session session = this.session(player);
        session.resetFlow();
        session.mode = Mode.PLAYER;
        session.page = 0;
        this.openPlayerList(player);
      });
    }
    buttons.add(this.t("Back", "Terug"));
    actions.add(() -> this.openMain(player));
    this.send(
      player,
      this.t("Challenge", "Uitdagen"),
      this.t("Choose the CPU or an online player.", "Kies de computer of een online speler."),
      buttons,
      actions
    );
  }

  private void openPlayerList(final Player player) {
    if (this.plugin.boardManager().inGame(player)) {
      player.sendMessage(this.plugin.config().messages().alreadyInGame());
      this.openChallenge(player);
      return;
    }
    final List<Player> opponents = onlineOpponents(player);
    if (opponents.isEmpty()) {
      this.send(
        player,
        this.t("Challenge a Player", "Daag een speler uit"),
        this.t("Nobody else is online to challenge.", "Er is niemand anders online om uit te dagen."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.openChallenge(player))
      );
      return;
    }
    this.sendPaged(
      player,
      this.t("Challenge a Player", "Daag een speler uit"),
      this.t("Pick a player to challenge.", "Kies een speler om uit te dagen."),
      opponents.stream().map(opponent -> opponent.getName() + (this.plugin.boardManager().inGame(opponent)
        ? this.t(" (in a match)", " (in een partij)")
        : "")).toList(),
      index -> {
        final Player opponent = opponents.get(index);
        if (!opponent.isOnline()) {
          player.sendMessage(this.plugin.config().messages().opponentOffline(ChessPlayer.offlinePlayer(opponent)));
          this.openPlayerList(player);
          return;
        }
        if (this.plugin.boardManager().inGame(opponent)) {
          player.sendMessage(this.plugin.config().messages().opponentAlreadyInGame(opponent));
          this.openPlayerList(player);
          return;
        }
        this.session(player).opponentId = opponent.getUniqueId();
        this.session(player).page = 0;
        this.openBoardSelect(player);
      },
      () -> this.openChallenge(player)
    );
  }

  private void openBoardSelect(final Player player) {
    final Session session = this.session(player);
    final List<ChessBoard> boards = this.matchActions.playableBoards();
    if (boards.isEmpty()) {
      this.send(
        player,
        this.t("Choose a Board", "Kies een bord"),
        this.t("Every board is occupied or reserved for CPU games.", "Elk bord is bezet of alleen voor computerpartijen."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.backFromBoard(player))
      );
      return;
    }
    if (boards.size() == 1 && session.boardName == null) {
      session.boardName = boards.getFirst().name();
      if (session.mode == Mode.RESUME) {
        this.resumeSelected(player);
      } else {
        this.openColor(player);
      }
      return;
    }
    this.sendPaged(
      player,
      this.t("Choose a Board", "Kies een bord"),
      this.t("Pick a board.", "Kies een bord."),
      boards.stream().map(board -> board.name() + (board.hasGame()
        ? this.t(" (in use, join queue)", " (bezet, wachtrij)")
        : this.t(" (free)", " (vrij)"))).toList(),
      index -> {
        session.boardName = boards.get(index).name();
        if (session.mode == Mode.RESUME) {
          this.resumeSelected(player);
        } else {
          this.openColor(player);
        }
      },
      () -> this.backFromBoard(player)
    );
  }

  private void openColor(final Player player) {
    this.send(
      player,
      this.t("Choose Your Color", "Kies je kleur"),
      this.t("Pick white, black, or random.", "Kies wit, zwart of willekeurig."),
      List.of(
        this.t("White", "Wit"),
        this.t("Random", "Willekeurig"),
        this.t("Black", "Zwart"),
        this.t("Back", "Terug")
      ),
      List.of(
        () -> this.chooseColor(player, PieceColor.WHITE),
        () -> this.chooseColor(player, ThreadLocalRandom.current().nextBoolean() ? PieceColor.WHITE : PieceColor.BLACK),
        () -> this.chooseColor(player, PieceColor.BLACK),
        () -> {
          this.session(player).boardName = null;
          this.openBoardSelect(player);
        }
      )
    );
  }

  private void chooseColor(final Player player, final PieceColor color) {
    this.session(player).color = color;
    if (this.session(player).mode == Mode.CPU) {
      this.openElo(player);
    } else {
      this.openTime(player);
    }
  }

  private void openElo(final Player player) {
    final List<String> buttons = new ArrayList<>();
    final List<Runnable> actions = new ArrayList<>();
    for (final int elo : this.plugin.engineEloRange().choices()) {
      buttons.add(this.t("CPU ", "Computer ") + elo + " — " + this.eloLabel(elo));
      actions.add(() -> {
        this.session(player).cpuElo = elo;
        this.openTime(player);
      });
    }
    buttons.add(this.t("Back", "Terug"));
    actions.add(() -> this.openColor(player));
    this.send(
      player,
      this.t("CPU Strength", "Sterkte van de computer"),
      this.t("Pick how strong the computer should be.", "Kies hoe sterk de computer moet zijn."),
      buttons,
      actions
    );
  }

  private void openTime(final Player player) {
    final List<String> buttons = new ArrayList<>();
    final List<Runnable> actions = new ArrayList<>();
    buttons.add(this.t("No clock", "Geen klok"));
    actions.add(() -> {
      this.session(player).timeControl = null;
      this.startSelected(player);
    });
    for (final TimeControlSettings time : TIME_CONTROLS) {
      buttons.add(time.toString());
      actions.add(() -> {
        this.session(player).timeControl = time;
        this.startSelected(player);
      });
    }
    buttons.add(this.t("Back", "Terug"));
    actions.add(() -> {
      if (this.session(player).mode == Mode.CPU) {
        this.openElo(player);
      } else {
        this.openColor(player);
      }
    });
    this.send(
      player,
      this.t("Time Control", "Speeltempo"),
      this.t("Pick a clock, or play without one.", "Kies een klok, of speel zonder klok."),
      buttons,
      actions
    );
  }

  private void startSelected(final Player player) {
    final Session session = this.session(player);
    final @Nullable ChessBoard board = session.boardName == null ? null : this.plugin.boardManager().board(session.boardName);
    if (board == null || session.color == null) {
      this.openChallenge(player);
      return;
    }
    if (session.mode == Mode.CPU) {
      if (session.cpuElo == null) {
        this.openElo(player);
        return;
      }
      this.matchActions.challengeCpu(player, board, session.color, session.cpuElo, session.timeControl);
      session.resetFlow();
      return;
    }
    if (session.opponentId == null) {
      this.openChallenge(player);
      return;
    }
    final @Nullable Player opponent = Bukkit.getPlayer(session.opponentId);
    if (opponent == null || !opponent.isOnline()) {
      player.sendMessage(this.plugin.config().messages().opponentOffline(
        this.plugin.database().onlineOrCachedPlayer(session.opponentId).join()
      ));
      session.resetFlow();
      return;
    }
    this.matchActions.challengePlayer(player, board, opponent, session.color, session.timeControl);
    session.resetFlow();
  }

  private void resumeSelected(final Player player) {
    final Session session = this.session(player);
    final @Nullable ChessBoard board = session.boardName == null ? null : this.plugin.boardManager().board(session.boardName);
    if (board == null || session.resumeMatchId == null) {
      this.openPaused(player);
      return;
    }
    this.matchActions.resumeMatch(player, board, session.resumeMatchId);
    session.resetFlow();
  }

  private void openMatch(final Player player) {
    final @Nullable ChessBoard board = this.matchActions.playerBoard(player);
    if (board == null) {
      player.sendMessage(this.plugin.config().messages().mustBeInMatch());
      this.openMain(player);
      return;
    }
    final ChessGame game = board.game();
    final List<String> buttons = new ArrayList<>();
    final List<Runnable> actions = new ArrayList<>();
    buttons.add(this.t("Forfeit", "Opgeven"));
    actions.add(() -> this.matchActions.forfeit(player));
    buttons.add(this.t("Pause Match", "Partij pauzeren"));
    actions.add(() -> this.matchActions.pauseMatch(player));
    if (this.plugin.boardManager().pauseProposals().getIfPresent(player.getUniqueId()) != null) {
      buttons.add(this.t("Accept Pause", "Pauze accepteren"));
      actions.add(() -> this.matchActions.acceptPause(player));
    }
    buttons.add(this.t("Toggle Legal Moves", "Geldige zetten tonen"));
    actions.add(() -> {
      this.matchActions.toggleLegalMoves(player);
      this.openMatch(player);
    });
    buttons.add(this.t("Next Promotion", "Volgende promotie"));
    actions.add(() -> this.openPromotion(player));
    buttons.add(this.t("Back", "Terug"));
    actions.add(() -> this.openMain(player));
    this.send(
      player,
      this.t("Current Match", "Huidige partij"),
      this.t("Match on ", "Partij op ") + board.name() + "\n"
        + plain(game.white().name()) + this.t(" vs ", " tegen ") + plain(game.black().name()) + "\n"
        + this.t("Move pieces on the chessboard itself, or type a move such as h4h5.", "Zet stukken op het schaakbord zelf, of typ een zet zoals h4h5."),
      buttons,
      actions
    );
  }

  private void openPromotion(final Player player) {
    this.send(
      player,
      this.t("Next Promotion", "Volgende promotie"),
      this.t("Choose the piece for your next promotion.", "Kies het stuk voor je volgende promotie."),
      List.of(
        this.t("Queen", "Dame"),
        this.t("Rook", "Toren"),
        this.t("Knight", "Paard"),
        this.t("Bishop", "Loper"),
        this.t("Back", "Terug")
      ),
      List.of(
        () -> this.matchActions.nextPromotion(player, PieceType.QUEEN),
        () -> this.matchActions.nextPromotion(player, PieceType.ROOK),
        () -> this.matchActions.nextPromotion(player, PieceType.KNIGHT),
        () -> this.matchActions.nextPromotion(player, PieceType.BISHOP),
        () -> this.openMatch(player)
      )
    );
  }

  private boolean renderLeaderboard(final Player player) {
    final Session session = this.session(player);
    if (session.leaderboard.isEmpty()) {
      return this.send(
        player,
        this.t("Leaderboard", "Ranglijst"),
        this.t("Nobody has finished a rated match.", "Nog niemand heeft een gewaardeerde partij uitgespeeld."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.openMain(player))
      );
    }
    return this.sendPaged(
      player,
      this.t("Leaderboard", "Ranglijst"),
      this.t("Tap a player to see rating, peak, and rated matches.", "Tik op een speler voor rating, piek en gewaardeerde partijen."),
      session.leaderboard.stream().map(entry -> "#" + entry.rank + " " + entry.name + " — " + entry.rating).toList(),
      index -> this.openLeaderboardDetail(player, session.leaderboard.get(index)),
      () -> this.openMain(player)
    );
  }

  private void openLeaderboardDetail(final Player player, final LeaderboardEntry entry) {
    this.send(
      player,
      "#" + entry.rank + " " + entry.name,
      this.t("Rating: ", "Rating: ") + entry.rating + "\n"
        + this.t("Peak: ", "Piek: ") + entry.peakRating + "\n"
        + this.t("Rated matches: ", "Gewaardeerde partijen: ") + entry.ratedMatches,
      List.of(this.t("Back", "Terug")),
      List.of(() -> this.renderLeaderboard(player))
    );
  }

  private boolean renderHistory(final Player player) {
    final Session session = this.session(player);
    if (session.history.isEmpty()) {
      return this.send(
        player,
        this.t("Match History", "Partijgeschiedenis"),
        this.t("You have not finished a match yet.", "Je hebt nog geen partij uitgespeeld."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.openMain(player))
      );
    }
    return this.sendPaged(
      player,
      this.t("Match History", "Partijgeschiedenis"),
      this.t("Tap a match to see the details.", "Tik op een partij voor de details."),
      session.history.stream().map(match -> this.historyLabel(player, match)).toList(),
      index -> this.openHistoryDetail(player, session.history.get(index)),
      () -> this.openMain(player)
    );
  }

  private void openHistoryDetail(final Player player, final GameState match) {
    final boolean viewerWhite = player.getUniqueId().equals(match.whiteId());
    final String opponent = viewerWhite
      ? (match.blackCpu() ? this.t("CPU", "Computer") : this.nameOrUnknown(match.blackId()))
      : (match.whiteCpu() ? this.t("CPU", "Computer") : this.nameOrUnknown(match.whiteId()));
    final String result = match.result() == null
      ? this.t("Unknown", "Onbekend")
      : plain(match.result().describe(this.plugin.config().messages()));
    final String date = match.lastUpdated() == null ? this.t("Unknown", "Onbekend") : match.lastUpdated().toLocalDateTime().toString().replace('T', ' ');
    final StringBuilder content = new StringBuilder();
    content.append(this.t("Opponent: ", "Tegenstander: ")).append(opponent).append('\n');
    content.append(this.t("You played as ", "Jij speelde met ")).append(viewerWhite ? this.t("White", "wit") : this.t("Black", "zwart")).append('\n');
    content.append(this.t("Result: ", "Uitslag: ")).append(result).append('\n');
    content.append(this.t("Date: ", "Datum: ")).append(date).append('\n');
    if (match.result() != null && !match.result().noRatingChange()) {
      final int change = viewerWhite ? match.result().whiteEloChange() : match.result().blackEloChange();
      content.append(this.t("Rating change: ", "Ratingverschil: ")).append(change > 0 ? "+" : "").append(change).append('\n');
    }
    content.append(this.t("Moves: ", "Zetten: ")).append(match.moves().size()).append('\n');
    if (match.timeControlSettings() != null) {
      content.append(this.t("Time control: ", "Speeltempo: ")).append(match.timeControlSettings()).append('\n');
    }
    content.append(this.t("Match: ", "Partij: ")).append(match.id());
    this.send(
      player,
      this.t("vs ", "tegen ") + opponent,
      content.toString(),
      List.of(this.t("Back", "Terug")),
      List.of(() -> this.renderHistory(player))
    );
  }

  private boolean renderBoards(final Player player) {
    final List<ChessBoard> boards = List.copyOf(this.plugin.boardManager().boards());
    if (boards.isEmpty()) {
      return this.send(
        player,
        this.t("Boards", "Borden"),
        this.t("No chess boards have been created yet.", "Er zijn nog geen schaakborden aangemaakt."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.openMain(player))
      );
    }
    return this.sendPaged(
      player,
      this.t("Boards", "Borden"),
      this.t("Tap a board to see where it is and who is playing.", "Tik op een bord om te zien waar het staat en wie er speelt."),
      boards.stream().map(board -> board.name() + (board.hasGame() ? this.t(" (in use)", " (bezet)") : this.t(" (free)", " (vrij)"))).toList(),
      index -> this.openBoardDetail(player, boards.get(index)),
      () -> this.openMain(player)
    );
  }

  private void openBoardDetail(final Player player, final ChessBoard board) {
    final boolean inUse = board.hasGame();
    final String players = inUse
      ? plain(board.game().white().name()) + this.t(" vs ", " tegen ") + plain(board.game().black().name())
      : this.t("Nobody", "Niemand");
    this.send(
      player,
      board.name(),
      this.t("World: ", "Wereld: ") + board.worldKey().asString() + "\n"
        + this.t("Location: ", "Locatie: ") + board.loc().x() + ", " + board.loc().y() + ", " + board.loc().z() + "\n"
        + this.t("Facing: ", "Richting: ") + this.facingName(board) + "\n"
        + (inUse ? this.t("Status: In use", "Status: Bezet") : this.t("Status: Free", "Status: Vrij")) + "\n"
        + this.t("Playing: ", "Spelers: ") + players,
      List.of(this.t("Back", "Terug")),
      List.of(() -> this.renderBoards(player))
    );
  }

  private boolean renderPaused(final Player player) {
    final Session session = this.session(player);
    if (session.paused.isEmpty()) {
      return this.send(
        player,
        this.t("Paused Matches", "Gepauzeerde partijen"),
        this.t("You have no paused games to resume.", "Je hebt geen gepauzeerde partijen om te hervatten."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.openMain(player))
      );
    }
    return this.sendPaged(
      player,
      this.t("Paused Matches", "Gepauzeerde partijen"),
      this.t("Tap a match, then choose a board to resume. Pieces return to the paused position. If the other player is human, they must accept.", "Tik op een partij en kies daarna een bord om te hervatten. De stukken gaan terug naar de stand bij de pauze. Als de ander een speler is, moet die het hervatten accepteren."),
      session.paused.stream().map(match -> {
        final String white = match.whiteCpu() ? this.t("CPU", "Computer") : this.nameOrUnknown(match.whiteId());
        final String black = match.blackCpu() ? this.t("CPU", "Computer") : this.nameOrUnknown(match.blackId());
        return white + this.t(" vs ", " tegen ") + black;
      }).toList(),
      index -> {
        session.mode = Mode.RESUME;
        session.resumeMatchId = session.paused.get(index).id();
        session.boardName = null;
        session.page = 0;
        this.openBoardSelect(player);
      },
      () -> this.openMain(player)
    );
  }

  private boolean renderHologramBoards(final Player player) {
    final List<ChessBoard> boards = List.copyOf(this.plugin.boardManager().boards());
    if (boards.isEmpty()) {
      return this.send(
        player,
        this.t("Move Hologram", "Hologram verplaatsen"),
        this.t("No chess boards have been created yet.", "Er zijn nog geen schaakborden aangemaakt."),
        List.of(this.t("Back", "Terug")),
        List.of(() -> this.openMain(player))
      );
    }
    return this.sendPaged(
      player,
      this.t("Move Hologram", "Hologram verplaatsen"),
      this.t("Pick a board, then stand where the hologram should go.", "Kies een bord en ga staan waar het hologram moet komen."),
      boards.stream().map(ChessBoard::name).toList(),
      index -> this.openHologramEdit(player, boards.get(index)),
      () -> this.openMain(player)
    );
  }

  private void openHologramEdit(final Player player, final ChessBoard board) {
    this.session(player).boardName = board.name();
    this.send(
      player,
      this.t("Hologram", "Hologram"),
      board.name() + "\n" + this.t("Stand to the side of the board first.", "Ga eerst naast het bord staan."),
      List.of(
        this.t("Move hologram here", "Zet hologram hier"),
        this.t("Reset hologram", "Hologram terugzetten"),
        this.t("Back", "Terug")
      ),
      List.of(
        () -> {
          this.plugin.boardManager().setHologramPosition(board, player.getLocation());
          player.sendMessage(Component.text(this.t("Moved the hologram for ", "Hologram van ") + board.name() + this.t(" to your position.", " staat nu op jouw plek."), NamedTextColor.GREEN));
          this.openHologramEdit(player, board);
        },
        () -> {
          this.plugin.boardManager().setHologramPosition(board, null);
          player.sendMessage(Component.text(this.t("Reset the hologram for ", "Hologram van ") + board.name() + this.t(" above the board.", " staat weer boven het bord."), NamedTextColor.GREEN));
          this.openHologramEdit(player, board);
        },
        () -> this.renderHologramBoards(player)
      )
    );
  }

  private void openLanguage(final Player player) {
    if (!player.hasPermission(Permissions.COMMAND_LANGUAGE)) {
      this.openMain(player);
      return;
    }
    this.send(
      player,
      this.t("Language", "Taal"),
      this.plugin.dutch()
        ? "ChessCraft staat nu op Nederlands."
        : "ChessCraft is set to English.",
      List.of("English", "Nederlands", this.t("Back", "Terug")),
      List.of(
        () -> {
          this.plugin.dutch(false);
          player.sendMessage(Component.text("ChessCraft is now set to English.", NamedTextColor.GREEN));
          this.openLanguage(player);
        },
        () -> {
          this.plugin.dutch(true);
          player.sendMessage(Component.text("ChessCraft staat nu op Nederlands.", NamedTextColor.GREEN));
          this.openLanguage(player);
        },
        () -> this.openMain(player)
      )
    );
  }

  private void backFromBoard(final Player player) {
    final Session session = this.session(player);
    if (session.mode == Mode.PLAYER) {
      this.openPlayerList(player);
    } else if (session.mode == Mode.RESUME) {
      this.renderPaused(player);
    } else {
      this.openChallenge(player);
    }
  }

  private boolean sendPaged(
    final Player player,
    final String title,
    final String content,
    final List<String> labels,
    final java.util.function.IntConsumer choice,
    final Runnable back
  ) {
    final Session session = this.session(player);
    final int pages = Math.max(1, (int) Math.ceil(labels.size() / (double) PAGE_SIZE));
    session.page = Math.max(0, Math.min(session.page, pages - 1));
    final int start = session.page * PAGE_SIZE;
    final int end = Math.min(start + PAGE_SIZE, labels.size());
    final List<String> buttons = new ArrayList<>();
    final List<Runnable> actions = new ArrayList<>();
    for (int i = start; i < end; i++) {
      final int index = i;
      buttons.add(labels.get(i));
      actions.add(() -> choice.accept(index));
    }
    if (session.page > 0) {
      buttons.add(this.t("Previous Page", "Vorige pagina"));
      actions.add(() -> {
        session.page--;
        this.sendPaged(player, title, content, labels, choice, back);
      });
    }
    if (session.page + 1 < pages) {
      buttons.add(this.t("Next Page", "Volgende pagina"));
      actions.add(() -> {
        session.page++;
        this.sendPaged(player, title, content, labels, choice, back);
      });
    }
    buttons.add(this.t("Back", "Terug"));
    actions.add(back);
    return this.send(player, title, content + "\n" + this.t("Page ", "Pagina ") + (session.page + 1) + " / " + pages, buttons, actions);
  }

  private boolean send(
    final Player player,
    final String title,
    final String content,
    final List<String> buttons,
    final List<Runnable> actions
  ) {
    if (!player.isOnline()) {
      return false;
    }
    return FloodgateForms.send(this.plugin, player.getUniqueId(), title, content, buttons, index -> {
      if (!player.isOnline() || index < 0 || index >= actions.size()) {
        return;
      }
      actions.get(index).run();
    });
  }

  private Session session(final Player player) {
    return this.sessions.computeIfAbsent(player.getUniqueId(), id -> new Session());
  }

  private String historyLabel(final Player viewer, final GameState match) {
    final boolean viewerWhite = viewer.getUniqueId().equals(match.whiteId());
    final String opponent = viewerWhite
      ? (match.blackCpu() ? this.t("CPU", "Computer") : this.nameOrUnknown(match.blackId()))
      : (match.whiteCpu() ? this.t("CPU", "Computer") : this.nameOrUnknown(match.whiteId()));
    final String result = match.result() == null
      ? this.t("Unknown", "Onbekend")
      : plain(match.result().describe(this.plugin.config().messages()));
    return this.t("vs ", "tegen ") + opponent + " — " + result;
  }

  private String nameOrUnknown(final @Nullable UUID id) {
    if (id == null) {
      return this.t("Unknown", "Onbekend");
    }
    final @Nullable Player online = Bukkit.getPlayer(id);
    if (online != null) {
      return online.getName();
    }
    final String offline = Bukkit.getOfflinePlayer(id).getName();
    return offline == null ? this.t("Unknown", "Onbekend") : offline;
  }

  private String facingName(final ChessBoard board) {
    if (!this.plugin.dutch()) {
      return board.facing().name().toLowerCase();
    }
    return switch (board.facing()) {
      case NORTH -> "noord";
      case SOUTH -> "zuid";
      case EAST -> "oost";
      case WEST -> "west";
    };
  }

  private String eloLabel(final int elo) {
    if (elo <= 1400) {
      return this.t("Beginner", "Beginner");
    }
    if (elo <= 1600) {
      return this.t("Casual", "Recreatief");
    }
    if (elo <= 1800) {
      return this.t("Intermediate", "Gemiddeld");
    }
    if (elo <= 2200) {
      return this.t("Advanced", "Gevorderd");
    }
    return this.t("Master", "Meester");
  }

  private String t(final String english, final String dutch) {
    return this.plugin.dutch() ? dutch : english;
  }

  private static List<Player> onlineOpponents(final Player viewer) {
    final List<Player> players = new ArrayList<>();
    for (final Player online : Bukkit.getOnlinePlayers()) {
      if (!online.getUniqueId().equals(viewer.getUniqueId())) {
        players.add(online);
      }
    }
    players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
    return players;
  }

  private static String plain(final Component component) {
    return PlainTextComponentSerializer.plainText().serialize(component);
  }

  private enum Mode {
    CPU,
    PLAYER,
    RESUME
  }

  private record LeaderboardEntry(int rank, String name, int rating, int peakRating, int ratedMatches) {
  }

  private static final class Session {
    private Mode mode = Mode.CPU;
    private int page;
    private @Nullable String boardName;
    private @Nullable UUID opponentId;
    private @Nullable PieceColor color;
    private @Nullable Integer cpuElo;
    private @Nullable TimeControlSettings timeControl;
    private @Nullable UUID resumeMatchId;
    private List<GameState> paused = List.of();
    private List<LeaderboardEntry> leaderboard = List.of();
    private List<GameState> history = List.of();

    private void resetFlow() {
      this.mode = Mode.CPU;
      this.page = 0;
      this.boardName = null;
      this.opponentId = null;
      this.color = null;
      this.cpuElo = null;
      this.timeControl = null;
      this.resumeMatchId = null;
      this.paused = List.of();
      this.leaderboard = List.of();
      this.history = List.of();
    }
  }
}
