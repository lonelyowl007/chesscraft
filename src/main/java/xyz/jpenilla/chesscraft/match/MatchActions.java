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
package xyz.jpenilla.chesscraft.match;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.checkerframework.checker.nullness.qual.Nullable;
import xyz.jpenilla.chesscraft.BoardManager;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.ChessPlayer;
import xyz.jpenilla.chesscraft.GameState;
import xyz.jpenilla.chesscraft.command.CommandCompleted;
import xyz.jpenilla.chesscraft.config.Messages;
import xyz.jpenilla.chesscraft.data.BoardPosition;
import xyz.jpenilla.chesscraft.data.PVPChallenge;
import xyz.jpenilla.chesscraft.data.PVPChallengeImpl;
import xyz.jpenilla.chesscraft.data.PVPChallengeResumeMatchImpl;
import xyz.jpenilla.chesscraft.data.TimeControlSettings;
import xyz.jpenilla.chesscraft.data.piece.PieceColor;
import xyz.jpenilla.chesscraft.data.piece.PieceType;

public final class MatchActions {
  private final ChessCraft plugin;
  private final BoardManager boardManager;

  public MatchActions(final ChessCraft plugin) {
    this.plugin = plugin;
    this.boardManager = plugin.boardManager();
  }

  public boolean challengeCpu(
    final Player sender,
    final ChessBoard board,
    final PieceColor userColor,
    final int cpuElo,
    final @Nullable TimeControlSettings timeControl
  ) {
    if (this.boardManager.inGame(sender)) {
      sender.sendMessage(this.messages().alreadyInGame());
      return false;
    }
    if (!this.plugin.engineEloRange().contains(cpuElo)) {
      sender.sendMessage(this.messages().cpuEloOutOfRange(
        cpuElo,
        this.plugin.engineEloRange().min(),
        this.plugin.engineEloRange().max()
      ));
      return false;
    }
    if (canCancelCpuMatch(board)) {
      this.cancelCpuMatch(board);
    }
    if (board.autoCpuGame().cpuGamesOnly()) {
      sender.sendMessage(this.messages().boardOccupied(board.name()));
      return false;
    }
    if (board.hasGame()) {
      return this.plugin.matchQueue().enqueueCpu(sender, board, userColor, cpuElo, timeControl);
    }
    final ChessPlayer user = ChessPlayer.player(sender);
    final ChessPlayer cpu = ChessPlayer.cpu(cpuElo);
    board.startGame(
      userColor == PieceColor.WHITE ? user : cpu,
      userColor == PieceColor.BLACK ? user : cpu,
      timeControl
    );
    return true;
  }

  public boolean challengePlayer(
    final Player sender,
    final ChessBoard board,
    final Player opponent,
    final PieceColor userColor,
    final @Nullable TimeControlSettings timeControl
  ) {
    if (!opponent.isOnline()) {
      sender.sendMessage(this.messages().opponentOffline(ChessPlayer.offlinePlayer(opponent)));
      return false;
    }
    if (sender.equals(opponent)) {
      sender.sendMessage(net.kyori.adventure.text.Component.text(
        this.plugin.dutch() ? "Je kunt jezelf niet uitdagen." : "You cannot challenge yourself.",
        net.kyori.adventure.text.format.NamedTextColor.RED
      ));
      return false;
    } else if (this.boardManager.inGame(sender)) {
      sender.sendMessage(this.messages().alreadyInGame());
      return false;
    } else if (this.boardManager.inGame(opponent)) {
      sender.sendMessage(this.messages().opponentAlreadyInGame(opponent));
      return false;
    } else if (canCancelCpuMatch(board)) {
      this.cancelCpuMatch(board);
    } else if (board.autoCpuGame().cpuGamesOnly()) {
      sender.sendMessage(this.messages().boardOccupied(board.name()));
      return false;
    } else if (board.hasGame() || this.boardHasPendingChallenge(board)) {
      return this.plugin.matchQueue().enqueuePlayers(sender, opponent, board, userColor, timeControl);
    }
    final ChessPlayer user = ChessPlayer.player(sender);
    final ChessPlayer opp = ChessPlayer.player(opponent);
    this.boardManager.challenges().put(
      opponent.getUniqueId(),
      new PVPChallengeImpl(board, sender, opponent, userColor, timeControl)
    );
    sender.sendMessage(this.messages().challengeSent(user, opp, userColor));
    opponent.sendMessage(this.messages().challengeReceived(user, opp, userColor, timeControl));
    return true;
  }

  public boolean accept(final Player sender) {
    final @Nullable PVPChallenge challenge = this.pollChallenge(sender, true);
    if (challenge == null) {
      return false;
    }
    if (!challenge.challenger().isOnline()) {
      sender.sendMessage(this.messages().opponentOffline(ChessPlayer.offlinePlayer(challenge.challenger())));
      return false;
    }
    if (this.boardManager.inGame(challenge.challenger())) {
      sender.sendMessage(this.messages().opponentAlreadyInGame(challenge.challenger()));
      return false;
    }

    if (challenge.board().hasGame() && !(challenge instanceof PVPChallenge.ResumeMatch)) {
      return this.plugin.matchQueue().enqueuePlayers(
        challenge.challenger(),
        challenge.player(),
        challenge.board(),
        challenge.challengerColor(),
        challenge.timeControl()
      );
    }
    this.teleportDuelists(challenge);
    if (challenge instanceof PVPChallenge.ResumeMatch resume) {
      resume.board().resumeGame(resume.state());
    } else {
      challenge.board().startGame(challenge.white(), challenge.black(), challenge.timeControl());
    }
    return true;
  }

  private void teleportDuelists(final PVPChallenge challenge) {
    final ChessBoard board = challenge.board();
    final Location location = board.toWorld(new BoardPosition(3, 3)).toLocation(board.world()).add(0.5, 1.0, 0.5);
    this.plugin.returnLocations().teleportToBoard(challenge.challenger(), location);
    this.plugin.returnLocations().teleportToBoard(challenge.player(), location);
  }

  public boolean extendTime(final Player sender) {
    final ChessBoard board = this.playerBoard(sender);
    if (board == null) {
      sender.sendMessage(this.messages().mustBeInMatch());
      return false;
    }
    if (!this.nearBoard(sender, board)) {
      sender.sendMessage(this.messages().mustBeNearBoard());
      return false;
    }
    board.game().markTurnActivity();
    sender.sendMessage(this.messages().idleTimeExtended());
    return true;
  }

  public boolean nearBoard(final Player player, final ChessBoard board) {
    if (!player.getWorld().getKey().equals(board.worldKey())) {
      return false;
    }
    final var center = board.toWorld(new xyz.jpenilla.chesscraft.data.BoardPosition(3, 3));
    final double dx = player.getLocation().getX() - (center.x() + 0.5);
    final double dy = player.getLocation().getY() - center.y();
    final double dz = player.getLocation().getZ() - (center.z() + 0.5);
    final double range = this.plugin.config().boardProximityRange();
    return dx * dx + dy * dy + dz * dz <= range * range;
  }

  public boolean deny(final Player sender) {
    final @Nullable PVPChallenge challenge = this.pollChallenge(sender, true);
    if (challenge == null) {
      return false;
    }
    if (challenge.challenger().isOnline()) {
      challenge.challenger().sendMessage(this.messages().challengeDenied(
        ChessPlayer.player(challenge.challenger()),
        ChessPlayer.player(challenge.player()),
        challenge.challengerColor()
      ));
    }
    sender.sendMessage(this.messages().challengeDeniedFeedback(
      ChessPlayer.offlinePlayer(challenge.challenger()),
      ChessPlayer.player(challenge.player()),
      challenge.challengerColor()
    ));
    return true;
  }

  public boolean forfeit(final Player sender) {
    final ChessBoard board = this.playerBoard(sender);
    if (board == null) {
      sender.sendMessage(this.messages().mustBeInMatch());
      return false;
    }
    board.game().forfeit(board.game().color(ChessPlayer.player(sender)));
    return true;
  }

  public boolean pauseMatch(final Player sender) {
    final ChessBoard board = this.playerBoard(sender);
    if (board == null) {
      sender.sendMessage(this.messages().mustBeInMatch());
      return false;
    }
    final ChessPlayer opponent = board.game().player(board.game().color(ChessPlayer.player(sender)).other());
    if (opponent.isCpu()) {
      this.boardManager.pauseMatch(board);
    } else {
      this.boardManager.pauseProposals().put(((ChessPlayer.OnlinePlayer) opponent).uuid(), new Object());
      sender.sendMessage(this.messages().pauseProposedSender(board.game(), board.game().color(ChessPlayer.player(sender))));
      opponent.sendMessage(this.messages().pauseProposedRecipient(board.game(), board.game().color(ChessPlayer.player(sender)).other()));
    }
    return true;
  }

  public boolean acceptPause(final Player sender) {
    final ChessBoard board = this.playerBoard(sender);
    if (board == null) {
      sender.sendMessage(this.messages().mustBeInMatch());
      return false;
    }
    final @Nullable Object proposal = this.boardManager.pauseProposals().getIfPresent(sender.getUniqueId());
    if (proposal != null) {
      this.boardManager.pauseProposals().invalidate(sender.getUniqueId());
      this.boardManager.pauseMatch(board);
      return true;
    }
    sender.sendMessage(this.messages().noPauseProposed());
    return false;
  }

  public boolean toggleLegalMoves(final Player player) {
    final boolean hidden = player.getPersistentDataContainer().has(ChessGame.HIDE_LEGAL_MOVES_KEY);
    if (hidden) {
      player.getPersistentDataContainer().remove(ChessGame.HIDE_LEGAL_MOVES_KEY);
    } else {
      player.getPersistentDataContainer().set(ChessGame.HIDE_LEGAL_MOVES_KEY, PersistentDataType.BYTE, (byte) 1);
    }
    player.sendMessage(this.messages().showingLegalMoves(hidden));
    return true;
  }

  public boolean nextPromotion(final Player sender, final PieceType type) {
    final ChessBoard board = this.playerBoard(sender);
    if (board == null) {
      sender.sendMessage(this.messages().mustBeInMatch());
      return false;
    }
    board.game().nextPromotion(sender, type);
    sender.sendMessage(this.messages().nextPromotionSet(this.messages().pieceName(type)));
    return true;
  }

  public CompletableFuture<Boolean> resumeMatch(final Player sender, final ChessBoard board, final UUID id) {
    if (this.boardManager.inGame(sender)) {
      sender.sendMessage(this.messages().alreadyInGame());
      return CompletableFuture.completedFuture(false);
    } else if (board.hasGame() || board.autoCpuGame().cpuGamesOnly() || this.boardHasPendingChallenge(board)) {
      sender.sendMessage(this.messages().boardOccupied(board.name()));
      return CompletableFuture.completedFuture(false);
    }

    return this.plugin.database().queryMatch(id).thenApplyAsync(matchOptional -> {
      if (matchOptional.isEmpty()) {
        sender.sendMessage(this.messages().noPausedMatch(id));
        return false;
      }
      final GameState match = matchOptional.get();
      if (match.result() != null) {
        sender.sendMessage(this.messages().noPausedMatch(id));
        return false;
      }

      final @Nullable PieceColor color = match.color(sender.getUniqueId());
      if (color == null) {
        throw CommandCompleted.withMessage(this.messages().youAreNotInThisMatch());
      }
      if (!match.cpu(color.other())) {
        final UUID opponentId = match.playerId(color.other());
        final @Nullable Player player = Bukkit.getPlayer(opponentId);
        if (player == null) {
          sender.sendMessage(this.messages().opponentOffline(
            this.plugin.database().onlineOrCachedPlayer(opponentId).join()
          ));
          return false;
        }
        if (this.boardManager.inGame(player)) {
          sender.sendMessage(this.messages().opponentAlreadyInGame(player));
          return false;
        }
        sender.sendMessage(this.messages().challengeSent(
          color == PieceColor.WHITE ? match.white() : match.black(),
          color == PieceColor.WHITE ? match.black() : match.white(),
          color
        ));
        this.boardManager.challenges().put(opponentId, new PVPChallengeResumeMatchImpl(board, sender, player, color.other(), match.timeControlSettings(), match));
        player.sendMessage(this.messages().resumeChallengeReceived(
          color == PieceColor.WHITE ? match.white() : match.black(),
          color == PieceColor.WHITE ? match.black() : match.white(),
          color,
          match.timeControlSettings()
        ));
        return true;
      }

      board.resumeGame(match);
      return true;
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin));
  }

  public List<ChessBoard> playableBoards() {
    return this.boardManager.boards().stream()
      .filter(board -> {
        if (board.autoCpuGame().cpuGamesOnly()) {
          return false;
        }
        return true;
      })
      .toList();
  }

  public @Nullable ChessBoard playerBoard(final Player sender) {
    return this.boardManager.activeBoards().stream()
      .filter(b -> b.game().hasPlayer(sender))
      .findFirst()
      .orElse(null);
  }

  public @Nullable PVPChallenge incomingChallenge(final Player player) {
    return this.boardManager.challenges().getIfPresent(player.getUniqueId());
  }

  public @Nullable PVPChallenge outgoingChallenge(final Player player) {
    return this.boardManager.challenges().asMap().values().stream()
      .filter(challenge -> challenge.challenger().getUniqueId().equals(player.getUniqueId()))
      .findFirst()
      .orElse(null);
  }

  public boolean boardHasPendingChallenge(final ChessBoard board) {
    return this.boardManager.challenges().asMap().values().stream().anyMatch(c -> c.board() == board);
  }

  public static boolean canCancelCpuMatch(final ChessBoard board) {
    return board.hasGame() && board.game().cpuVsCpu() && board.autoCpuGame().enabled && board.autoCpuGame().allowPlayerUse;
  }

  public void cancelCpuMatch(final ChessBoard board) {
    this.boardManager.delayAutoCpu(board);
    final ChessGame game = board.game();
    game.recordHologram("cancelled", "", "");
    board.endGameAndWait();
    game.audience().sendMessage(this.messages().matchCancelled());
  }

  private @Nullable PVPChallenge pollChallenge(final Player sender, final boolean notifyIfMissing) {
    final @Nullable PVPChallenge challenge = this.boardManager.challenges().getIfPresent(sender.getUniqueId());
    if (challenge == null) {
      if (notifyIfMissing) {
        sender.sendMessage(this.messages().noPendingChallenge());
      }
      return null;
    }
    this.boardManager.challenges().invalidate(sender.getUniqueId());
    return challenge;
  }

  private Messages messages() {
    return this.plugin.config().messages();
  }
}
