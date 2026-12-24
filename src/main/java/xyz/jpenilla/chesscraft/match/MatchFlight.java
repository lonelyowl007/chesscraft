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
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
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
  private final NamespacedKey allowFlightKey;
  private final NamespacedKey flyingKey;
  private final NamespacedKey gameModeKey;
  private final NamespacedKey boardKey;
  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
  private final Set<UUID> teleporting = ConcurrentHashMap.newKeySet();
  private @Nullable BukkitTask watchTask;

  public MatchFlight(final ChessCraft plugin) {
    this.plugin = plugin;
    this.allowFlightKey = new NamespacedKey(plugin, "match_flight_allow");
    this.flyingKey = new NamespacedKey(plugin, "match_flight_flying");
    this.gameModeKey = new NamespacedKey(plugin, "match_flight_mode");
    this.boardKey = new NamespacedKey(plugin, "match_flight_board");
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
      return;
    }
    this.restoreIfSaved(player);
  }

  public void restore(final Player player) {
    final @Nullable Session session = this.sessions.remove(player.getUniqueId());
    final @Nullable Session saved = session != null ? session : this.readSaved(player);
    if (saved == null) {
      return;
    }
    this.restoreState(player, saved);
    this.clearSaved(player);
  }

  public void restoreIfSaved(final Player player) {
    if (this.playingBoard(player) != null) {
      return;
    }
    if (this.sessions.containsKey(player.getUniqueId()) || this.readSaved(player) != null) {
      this.restore(player);
    }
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
    if (online != null && online.isOnline()) {
      this.restore(online);
    }
    // Keep the saved flight state when the player is offline. Join restores it.
  }

  private void grant(final Player player, final ChessBoard board) {
    final Session session = this.sessions.computeIfAbsent(player.getUniqueId(), uuid -> {
      final @Nullable Session saved = this.readSaved(player);
      if (saved != null) {
        return saved;
      }
      return new Session(
        board.name(),
        player.getAllowFlight(),
        player.isFlying(),
        player.getGameMode()
      );
    });
    this.writeSaved(player, session);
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
    // Turn flight off before any teleport. A failed teleport must not leave match flight on.
    player.setFlying(keepFlight && session.flying);
    player.setAllowFlight(keepFlight);
    if (!keepFlight && this.airborne(player)) {
      final @Nullable ChessBoard board = this.plugin.boardManager().board(session.boardName);
      if (board != null) {
        try {
          this.teleportToStart(player, board);
        } catch (final RuntimeException ignored) {
          // Flight is already restored.
        }
      }
    }
  }

  private void writeSaved(final Player player, final Session session) {
    final PersistentDataContainer data = player.getPersistentDataContainer();
    data.set(this.allowFlightKey, PersistentDataType.BYTE, (byte) (session.allowFlight ? 1 : 0));
    data.set(this.flyingKey, PersistentDataType.BYTE, (byte) (session.flying ? 1 : 0));
    data.set(this.gameModeKey, PersistentDataType.STRING, session.gameMode.name());
    data.set(this.boardKey, PersistentDataType.STRING, session.boardName);
  }

  private @Nullable Session readSaved(final Player player) {
    final PersistentDataContainer data = player.getPersistentDataContainer();
    final @Nullable String boardName = data.get(this.boardKey, PersistentDataType.STRING);
    final @Nullable String mode = data.get(this.gameModeKey, PersistentDataType.STRING);
    if (boardName == null || mode == null || !data.has(this.allowFlightKey, PersistentDataType.BYTE)) {
      return null;
    }
    final GameMode gameMode;
    try {
      gameMode = GameMode.valueOf(mode);
    } catch (final IllegalArgumentException ignored) {
      return null;
    }
    return new Session(
      boardName,
      data.getOrDefault(this.allowFlightKey, PersistentDataType.BYTE, (byte) 0) != 0,
      data.getOrDefault(this.flyingKey, PersistentDataType.BYTE, (byte) 0) != 0,
      gameMode
    );
  }

  private void clearSaved(final Player player) {
    final PersistentDataContainer data = player.getPersistentDataContainer();
    data.remove(this.allowFlightKey);
    data.remove(this.flyingKey);
    data.remove(this.gameModeKey);
    data.remove(this.boardKey);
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
