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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.checkerframework.checker.nullness.qual.Nullable;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessPlayer;
import xyz.jpenilla.chesscraft.data.BoardPosition;
import xyz.jpenilla.chesscraft.data.TimeControlSettings;
import xyz.jpenilla.chesscraft.data.piece.PieceColor;

public final class MatchQueue {
  private final ChessCraft plugin;
  private final Map<String, Deque<QueuedMatch>> queues = new ConcurrentHashMap<>();
  private final Map<String, PendingStart> pending = new ConcurrentHashMap<>();
  private final Map<UUID, String> playerBoards = new ConcurrentHashMap<>();

  public MatchQueue(final ChessCraft plugin) {
    this.plugin = plugin;
  }

  public boolean enqueueCpu(
    final Player player,
    final ChessBoard board,
    final PieceColor color,
    final int cpuElo,
    final @Nullable TimeControlSettings timeControl
  ) {
    if (this.playerBoards.containsKey(player.getUniqueId())) {
      player.sendMessage(this.plugin.config().messages().queuedForBoard(board.name()));
      return true;
    }
    this.queue(board.name()).addLast(QueuedMatch.cpu(board.name(), player.getUniqueId(), color, cpuElo, timeControl));
    this.playerBoards.put(player.getUniqueId(), board.name());
    player.sendMessage(this.plugin.config().messages().queuedForBoard(board.name()));
    this.tryStartNext(board);
    return true;
  }

  public boolean enqueuePlayers(
    final Player challenger,
    final Player opponent,
    final ChessBoard board,
    final PieceColor challengerColor,
    final @Nullable TimeControlSettings timeControl
  ) {
    if (this.playerBoards.containsKey(challenger.getUniqueId()) || this.playerBoards.containsKey(opponent.getUniqueId())) {
      challenger.sendMessage(this.plugin.config().messages().queuedForBoard(board.name()));
      return true;
    }
    this.queue(board.name()).addLast(QueuedMatch.players(
      board.name(),
      challenger.getUniqueId(),
      opponent.getUniqueId(),
      challengerColor,
      timeControl
    ));
    this.playerBoards.put(challenger.getUniqueId(), board.name());
    this.playerBoards.put(opponent.getUniqueId(), board.name());
    challenger.sendMessage(this.plugin.config().messages().queuedForBoard(board.name()));
    opponent.sendMessage(this.plugin.config().messages().queuedForBoard(board.name()));
    this.tryStartNext(board);
    return true;
  }

  public boolean cancel(final Player player) {
    final @Nullable String boardName = this.playerBoards.remove(player.getUniqueId());
    if (boardName == null) {
      player.sendMessage(this.plugin.config().messages().notInQueue());
      return false;
    }
    final @Nullable PendingStart start = this.pending.get(boardName);
    if (start != null && start.match.contains(player.getUniqueId())) {
      this.cancelPending(boardName, true);
    } else {
      final QueuedMatch match = this.findMatch(boardName, player.getUniqueId());
      this.queue(boardName).removeIf(queued -> queued.contains(player.getUniqueId()));
      this.clearPlayers(match);
    }
    player.sendMessage(this.plugin.config().messages().queueCancelled());
    final @Nullable ChessBoard board = this.plugin.boardManager().board(boardName);
    if (board != null) {
      this.tryStartNext(board);
    }
    return true;
  }

  public void onBoardFreed(final ChessBoard board) {
    if (!this.plugin.isEnabled() || board.hasGame() || board.autoCpuGame().cpuGamesOnly()) {
      return;
    }
    this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.tryStartNext(board));
  }

  public void removePlayer(final UUID playerId) {
    final @Nullable String boardName = this.playerBoards.get(playerId);
    if (boardName == null) {
      return;
    }
    final @Nullable PendingStart start = this.pending.get(boardName);
    if (start != null && start.match.contains(playerId)) {
      this.cancelPending(boardName, true);
      final @Nullable ChessBoard board = this.plugin.boardManager().board(boardName);
      if (board != null) {
        this.tryStartNext(board);
      }
      return;
    }
    final QueuedMatch match = this.findMatch(boardName, playerId);
    this.queue(boardName).removeIf(queued -> queued.contains(playerId));
    this.clearPlayers(match);
  }

  public void close() {
    for (final PendingStart start : this.pending.values()) {
      start.task.cancel();
    }
    this.pending.clear();
    this.queues.clear();
    this.playerBoards.clear();
  }

  private void tryStartNext(final ChessBoard board) {
    if (board.hasGame() || this.pending.containsKey(board.name()) || board.autoCpuGame().cpuGamesOnly()) {
      return;
    }
    final Deque<QueuedMatch> queue = this.queue(board.name());
    while (!queue.isEmpty()) {
      final QueuedMatch match = queue.removeFirst();
      if (!this.playersReady(match)) {
        this.clearPlayers(match);
        this.notifySkip(match);
        continue;
      }
      this.beginCountdown(board, match);
      return;
    }
  }

  private void beginCountdown(final ChessBoard board, final QueuedMatch match) {
    final int seconds = this.plugin.config().queueTeleportDelaySeconds();
    this.tell(match, this.plugin.config().messages().queueTeleportWarning(board.name(), seconds));
    final BukkitTask task = this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> {
      this.pending.remove(board.name());
      if (board.hasGame() || !this.playersReady(match)) {
        this.clearPlayers(match);
        this.notifySkip(match);
        this.tryStartNext(board);
        return;
      }
      this.clearPlayers(match);
      this.teleport(match, board);
      this.startMatch(board, match);
      if (!match.cpu && !board.hasGame()) {
        this.offerReturn(match);
      }
    }, seconds * 20L);
    this.pending.put(board.name(), new PendingStart(match, task));
  }

  private void startMatch(final ChessBoard board, final QueuedMatch match) {
    final @Nullable Player first = Bukkit.getPlayer(match.playerOne);
    if (first == null) {
      this.tryStartNext(board);
      return;
    }
    if (match.cpu) {
      this.plugin.matchActions().challengeCpu(first, board, match.color, match.cpuElo, match.timeControl);
      return;
    }
    final @Nullable Player second = match.playerTwo == null ? null : Bukkit.getPlayer(match.playerTwo);
    if (second == null) {
      this.tryStartNext(board);
      return;
    }
    final ChessPlayer white = ChessPlayer.player(match.color == PieceColor.WHITE ? first : second);
    final ChessPlayer black = ChessPlayer.player(match.color == PieceColor.BLACK ? first : second);
    board.startGame(white, black, match.timeControl);
  }

  private void teleport(final QueuedMatch match, final ChessBoard board) {
    final Location location = board.toWorld(new BoardPosition(3, 3)).toLocation(board.world()).add(0.5, 1.0, 0.5);
    final @Nullable Player first = Bukkit.getPlayer(match.playerOne);
    if (first != null) {
      if (match.playerTwo != null) {
        this.plugin.returnLocations().teleportToBoard(first, location);
      } else {
        first.teleport(location);
      }
    }
    if (match.playerTwo != null) {
      final @Nullable Player second = Bukkit.getPlayer(match.playerTwo);
      if (second != null) {
        this.plugin.returnLocations().teleportToBoard(second, location);
      }
    }
  }

  private void offerReturn(final QueuedMatch match) {
    final @Nullable Player first = Bukkit.getPlayer(match.playerOne);
    if (first != null) {
      this.plugin.returnLocations().offerIfIdle(first);
    }
    if (match.playerTwo != null) {
      final @Nullable Player second = Bukkit.getPlayer(match.playerTwo);
      if (second != null) {
        this.plugin.returnLocations().offerIfIdle(second);
      }
    }
  }

  private boolean playersReady(final QueuedMatch match) {
    final @Nullable Player first = Bukkit.getPlayer(match.playerOne);
    if (first == null || !first.isOnline()) {
      return false;
    }
    if (match.playerTwo == null) {
      return true;
    }
    final @Nullable Player second = Bukkit.getPlayer(match.playerTwo);
    return second != null && second.isOnline();
  }

  private void cancelPending(final String boardName, final boolean skipped) {
    final @Nullable PendingStart start = this.pending.remove(boardName);
    if (start == null) {
      return;
    }
    start.task.cancel();
    this.clearPlayers(start.match);
    if (skipped) {
      this.notifySkip(start.match);
    }
  }

  private void notifySkip(final QueuedMatch match) {
    this.tell(match, this.plugin.config().messages().queueSkipped(match.boardName));
  }

  private void tell(final QueuedMatch match, final net.kyori.adventure.text.Component message) {
    final @Nullable Player first = Bukkit.getPlayer(match.playerOne);
    if (first != null) {
      first.sendMessage(message);
    }
    if (match.playerTwo != null) {
      final @Nullable Player second = Bukkit.getPlayer(match.playerTwo);
      if (second != null) {
        second.sendMessage(message);
      }
    }
  }

  private void clearPlayers(final @Nullable QueuedMatch match) {
    if (match == null) {
      return;
    }
    this.playerBoards.remove(match.playerOne);
    if (match.playerTwo != null) {
      this.playerBoards.remove(match.playerTwo);
    }
  }

  private @Nullable QueuedMatch findMatch(final String boardName, final UUID playerId) {
    return this.queue(boardName).stream().filter(match -> match.contains(playerId)).findFirst().orElse(null);
  }

  private Deque<QueuedMatch> queue(final String boardName) {
    return this.queues.computeIfAbsent(boardName, ignored -> new ArrayDeque<>());
  }

  private record QueuedMatch(
    String boardName,
    UUID playerOne,
    @Nullable UUID playerTwo,
    PieceColor color,
    int cpuElo,
    @Nullable TimeControlSettings timeControl,
    boolean cpu
  ) {
    static QueuedMatch cpu(
      final String boardName,
      final UUID player,
      final PieceColor color,
      final int cpuElo,
      final @Nullable TimeControlSettings timeControl
    ) {
      return new QueuedMatch(boardName, player, null, color, cpuElo, timeControl, true);
    }

    static QueuedMatch players(
      final String boardName,
      final UUID challenger,
      final UUID opponent,
      final PieceColor challengerColor,
      final @Nullable TimeControlSettings timeControl
    ) {
      return new QueuedMatch(boardName, challenger, opponent, challengerColor, 0, timeControl, false);
    }

    boolean contains(final UUID playerId) {
      return this.playerOne.equals(playerId) || playerId.equals(this.playerTwo);
    }
  }

  private record PendingStart(QueuedMatch match, BukkitTask task) {}
}
