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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.ChessPlayer;
import xyz.jpenilla.chesscraft.data.BoardPosition;
import xyz.jpenilla.chesscraft.data.Fen;
import xyz.jpenilla.chesscraft.data.Vec3i;
import xyz.jpenilla.chesscraft.data.piece.Piece;
import xyz.jpenilla.chesscraft.data.piece.PieceColor;

public final class BedrockPieceNames implements Listener {
  private static final double LOOK_REACH = 32.0D;
  private final ChessCraft plugin;
  private final NamespacedKey marker;
  private final Map<UUID, Label> labels = new ConcurrentHashMap<>();
  private @Nullable BukkitTask watchTask;

  public BedrockPieceNames(final ChessCraft plugin) {
    this.plugin = plugin;
    this.marker = new NamespacedKey(plugin, "bedrock_piece_name");
  }

  public void register() {
    this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
    this.watchTask = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::watchPlayers, 2L, 2L);
  }

  public void close() {
    if (this.watchTask != null) {
      this.watchTask.cancel();
      this.watchTask = null;
    }
    for (final Label label : this.labels.values()) {
      label.remove();
    }
    this.labels.clear();
  }

  @EventHandler
  public void quit(final PlayerQuitEvent event) {
    final @Nullable Label label = this.labels.remove(event.getPlayer().getUniqueId());
    if (label != null) {
      label.remove();
    }
  }

  private void watchPlayers() {
    for (final Player player : this.plugin.getServer().getOnlinePlayers()) {
      if (!FloodgateForms.isBedrock(player.getUniqueId())) {
        this.hide(player, false);
        continue;
      }
      this.showLookedPiece(player);
    }
  }

  private void showLookedPiece(final Player player) {
    final @Nullable Look look = this.lookedPiece(player);
    if (look == null) {
      this.hide(player, true);
      return;
    }
    final String name = this.plugin.config().messages().lookedPiece(look.piece());
    final Label label = this.labels.computeIfAbsent(player.getUniqueId(), id -> new Label());
    label.show(player, look.location(), name);
    player.sendActionBar(this.actionBar(player, look.board(), name));
    label.actionBar = true;
  }

  private Component actionBar(final Player player, final ChessBoard board, final String name) {
    final Component piece = Component.text(name, NamedTextColor.GOLD);
    if (!board.hasGame() || !board.game().hasPlayer(player)) {
      return piece;
    }
    final ChessGame game = board.game();
    final @Nullable PieceColor color = game.color(ChessPlayer.player(player));
    if (color == null || game.time(game.player(color)) == null) {
      return piece;
    }
    return this.plugin.config().messages().timeDisplay(game, color)
      .append(Component.text(" | ", NamedTextColor.GRAY))
      .append(piece);
  }

  private void hide(final Player player, final boolean clearActionBar) {
    final @Nullable Label label = this.labels.remove(player.getUniqueId());
    if (label == null) {
      return;
    }
    final boolean hadActionBar = label.actionBar;
    label.remove();
    if (clearActionBar && hadActionBar && player.isOnline() && !this.timedGame(player)) {
      player.sendActionBar(Component.empty());
    }
  }

  private boolean timedGame(final Player player) {
    for (final ChessBoard board : this.plugin.boardManager().activeBoards()) {
      if (!board.game().hasPlayer(player)) {
        continue;
      }
      final @Nullable PieceColor color = board.game().color(ChessPlayer.player(player));
      return color != null && board.game().time(board.game().player(color)) != null;
    }
    return false;
  }

  private @Nullable Look lookedPiece(final Player player) {
    final Location eye = player.getEyeLocation();
    for (final ChessBoard board : this.plugin.boardManager().boards()) {
      if (!board.worldKey().equals(player.getWorld().getKey())) {
        continue;
      }
      final @Nullable BoardPosition square = board.squareAlongLook(eye, eye.getDirection(), LOOK_REACH);
      if (square == null) {
        continue;
      }
      final @Nullable Piece piece = board.hasGame() ? board.game().piece(square) : Fen.STARTING_FEN.piece(square);
      if (piece == null) {
        continue;
      }
      return new Look(board, piece, this.labelLocation(board, square));
    }
    return null;
  }

  private Location labelLocation(final ChessBoard board, final BoardPosition square) {
    final Vec3i pos = board.toWorld(square);
    final World world = board.world();
    final double center = 0.5D * board.scale();
    return new Location(world, pos.x() + center, pos.y() + 1.15D * board.scale(), pos.z() + center);
  }

  private final class Label {
    private @Nullable UUID entityId;
    private @Nullable World world;
    private boolean actionBar;

    private void show(final Player player, final Location location, final String name) {
      TextDisplay display = this.entity();
      if (display == null || !display.getWorld().equals(location.getWorld())) {
        this.remove();
        display = location.getWorld().spawn(location, TextDisplay.class, spawned -> this.configure(spawned, name));
        this.entityId = display.getUniqueId();
        this.world = location.getWorld();
      } else {
        display.teleport(location);
        display.text(Component.text(name, NamedTextColor.GOLD));
      }
      player.showEntity(BedrockPieceNames.this.plugin, display);
    }

    private void configure(final TextDisplay display, final String name) {
      display.setVisibleByDefault(false);
      display.setPersistent(false);
      display.setBillboard(Display.Billboard.CENTER);
      display.setSeeThrough(true);
      display.setShadowed(true);
      display.setDefaultBackground(false);
      display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
      display.text(Component.text(name, NamedTextColor.GOLD));
      display.setTransformation(new Transformation(
        new Vector3f(),
        new AxisAngle4f(),
        new Vector3f(2.0F, 2.0F, 2.0F),
        new AxisAngle4f()
      ));
      display.getPersistentDataContainer().set(BedrockPieceNames.this.marker, PersistentDataType.BYTE, (byte) 1);
    }

    private @Nullable TextDisplay entity() {
      if (this.entityId == null || this.world == null) {
        return null;
      }
      return this.world.getEntity(this.entityId) instanceof TextDisplay display ? display : null;
    }

    private void remove() {
      final @Nullable TextDisplay display = this.entity();
      if (display != null) {
        display.remove();
      }
      this.entityId = null;
      this.world = null;
    }
  }

  private record Look(ChessBoard board, Piece piece, Location location) {
  }
}
