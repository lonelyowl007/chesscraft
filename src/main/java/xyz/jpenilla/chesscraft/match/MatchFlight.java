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

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import org.checkerframework.checker.nullness.qual.Nullable;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.ChessPlayer;
import xyz.jpenilla.chesscraft.data.BoardPosition;

public final class MatchFlight implements Listener {
  private final ChessCraft plugin;
  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
  private final Set<UUID> teleporting = ConcurrentHashMap.newKeySet();
  private @Nullable BukkitTask watchTask;

  public MatchFlight(final ChessCraft plugin) {
    this.plugin = plugin;
  }

  public void register() {
    this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
    this.watchTask = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::watchPlayers, 5L, 5L);
  }

  public void startGame(final ChessBoard board, final ChessGame game) {
    this.grantIfOnline(board, game.white());
    this.grantIfOnline(board, game.black());
  }

  public void endGame(final ChessBoard board, final ChessGame game) {
    this.restoreIfTracked(game.white());
    this.restoreIfTracked(game.black());
  }

  public void grantIfStillPlaying(final Player player) {
    final @Nullable ChessBoard board = this.playingBoard(player);
    if (board != null) {
      this.grant(player, board);
    }
  }

  public void restore(final Player player) {
    final @Nullable Session session = this.sessions.remove(player.getUniqueId());
    if (session == null) {
      return;
    }
    this.restoreState(player, session);
  }

  public void restoreAll() {
    for (final UUID uuid : Set.copyOf(this.sessions.keySet())) {
      final @Nullable Player player = Bukkit.getPlayer(uuid);
      if (player != null && player.isOnline()) {
        this.restore(player);
      } else {
        this.sessions.remove(uuid);
      }
    }
  }

  public void close() {
    if (this.watchTask != null) {
      this.watchTask.cancel();
      this.watchTask = null;
    }
    this.restoreAll();
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onMove(final PlayerMoveEvent event) {
    this.enforce(event.getPlayer(), event.getTo());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onTeleport(final PlayerTeleportEvent event) {
    this.enforce(event.getPlayer(), event.getTo());
  }

  @EventHandler
  public void onWorldChange(final PlayerChangedWorldEvent event) {
    final Player player = event.getPlayer();
    final @Nullable Session session = this.sessions.get(player.getUniqueId());
    if (session == null) {
      return;
    }
    final @Nullable ChessBoard board = this.plugin.boardManager().board(session.boardName);
    if (board != null && this.stillPlaying(player, board)) {
      if (!player.getWorld().getKey().equals(board.worldKey())) {
        this.returnToBoard(player, board);
      } else {
        this.applyFlight(player);
      }
      return;
    }
    this.restore(player);
  }

  @EventHandler
  public void onQuit(final PlayerQuitEvent event) {
    this.restore(event.getPlayer());
  }

  private void watchPlayers() {
    for (final UUID uuid : Set.copyOf(this.sessions.keySet())) {
      final @Nullable Player player = Bukkit.getPlayer(uuid);
      if (player == null || !player.isOnline()) {
        this.sessions.remove(uuid);
        continue;
      }
      this.enforce(player, player.getLocation());
    }
  }

  private void enforce(final Player player, final @Nullable Location to) {
    if (to == null || this.teleporting.contains(player.getUniqueId())) {
      return;
    }
    final @Nullable Session session = this.sessions.get(player.getUniqueId());
    if (session == null) {
      return;
    }
    final @Nullable ChessBoard board = this.plugin.boardManager().board(session.boardName);
    if (board == null || !this.stillPlaying(player, board)) {
      this.restore(player);
      return;
    }
    if (!to.getWorld().getKey().equals(board.worldKey()) || this.outsideRadius(board, to)) {
      this.returnToBoard(player, board);
    } else {
      this.applyFlight(player);
    }
  }

  private void grantIfOnline(final ChessBoard board, final ChessPlayer chessPlayer) {
    if (!(chessPlayer instanceof ChessPlayer.Player player)) {
      return;
    }
    final @Nullable Player online = Bukkit.getPlayer(player.uuid());
    if (online != null && online.isOnline()) {
      this.grant(online, board);
    }
  }

  private void restoreIfTracked(final ChessPlayer chessPlayer) {
    if (!(chessPlayer instanceof ChessPlayer.Player player)) {
      return;
    }
    final @Nullable Player online = Bukkit.getPlayer(player.uuid());
    if (online != null) {
      this.restore(online);
    } else {
      this.sessions.remove(player.uuid());
    }
  }

  private void grant(final Player player, final ChessBoard board) {
    this.sessions.computeIfAbsent(player.getUniqueId(), uuid -> new Session(
      board.name(),
      player.getAllowFlight(),
      player.isFlying(),
      player.getGameMode()
    ));
    this.applyFlight(player);
  }

  private void applyFlight(final Player player) {
    if (!player.getAllowFlight()) {
      player.setAllowFlight(true);
    }
  }

  private void restoreState(final Player player, final Session session) {
    final boolean keepFlight = session.allowFlight
      || session.gameMode == GameMode.CREATIVE
      || session.gameMode == GameMode.SPECTATOR;
    if (!keepFlight && this.airborne(player)) {
      final @Nullable ChessBoard board = this.plugin.boardManager().board(session.boardName);
      if (board != null) {
        this.teleportToStart(player, board);
      }
    }
    player.setFlying(keepFlight && session.flying);
    player.setAllowFlight(keepFlight);
  }

  private void returnToBoard(final Player player, final ChessBoard board) {
    final boolean flying = player.isFlying();
    this.teleportToStart(player, board);
    this.applyFlight(player);
    if (flying) {
      player.setFlying(true);
    }
    player.setFallDistance(0.0f);
  }

  private void teleportToStart(final Player player, final ChessBoard board) {
    this.teleporting.add(player.getUniqueId());
    try {
      player.teleport(this.startLocation(board));
      player.setFallDistance(0.0f);
    } finally {
      this.teleporting.remove(player.getUniqueId());
    }
  }

  private Location startLocation(final ChessBoard board) {
    return board.toWorld(new BoardPosition(3, 3)).toLocation(board.world()).add(0.5, 1.0, 0.5);
  }

  public boolean withinRadius(final Player player, final ChessBoard board) {
    return player.getWorld().getKey().equals(board.worldKey()) && !this.outsideRadius(board, player.getLocation());
  }

  private boolean outsideRadius(final ChessBoard board, final Location location) {
    final Location center = this.startLocation(board);
    final double dx = location.getX() - center.getX();
    final double dy = location.getY() - center.getY();
    final double dz = location.getZ() - center.getZ();
    final double radius = this.radius(board);
    return dx * dx + dy * dy + dz * dz > radius * radius;
  }

  public double radius(final ChessBoard board) {
    final double configured = this.plugin.config().matchFlightRadius();
    final double boardCover = board.scale() * 4.0 + 4.0;
    return Math.max(configured, boardCover);
  }

  private boolean airborne(final Player player) {
    if (player.isFlying() || player.getFallDistance() > 0.0f) {
      return true;
    }
    final Block feet = player.getLocation().getBlock();
    return !feet.getType().isSolid() && !feet.getRelative(0, -1, 0).getType().isSolid();
  }

  private boolean stillPlaying(final Player player, final ChessBoard board) {
    return board.hasGame() && board.game().hasPlayer(player);
  }

  private @Nullable ChessBoard playingBoard(final Player player) {
    for (final ChessBoard board : this.plugin.boardManager().activeBoards()) {
      if (board.game().hasPlayer(player)) {
        return board;
      }
    }
    return null;
  }

  private record Session(
    String boardName,
    boolean allowFlight,
    boolean flying,
    GameMode gameMode
  ) {}
}
