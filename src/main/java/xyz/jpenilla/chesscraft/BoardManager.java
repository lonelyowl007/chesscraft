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
package xyz.jpenilla.chesscraft;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.RemovalCause;
import io.leangen.geantyref.TypeToken;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import xyz.jpenilla.chesscraft.config.ConfigHelper;
import xyz.jpenilla.chesscraft.data.BoardPosition;
import xyz.jpenilla.chesscraft.data.CardinalDirection;
import xyz.jpenilla.chesscraft.data.PVPChallenge;
import xyz.jpenilla.chesscraft.data.Vec3d;
import xyz.jpenilla.chesscraft.data.Vec3i;
import xyz.jpenilla.chesscraft.display.BoardBoundUpdatingText;
import xyz.jpenilla.chesscraft.display.BoardDisplaySettings;
import xyz.jpenilla.chesscraft.display.settings.BoardStatusSettings;
import xyz.jpenilla.chesscraft.display.settings.MessageLogSettings;
import xyz.jpenilla.chesscraft.display.settings.PositionLabelSettings;
import xyz.jpenilla.chesscraft.match.MatchQueue;

public final class BoardManager implements Listener {
  static final NamespacedKey PIECE_KEY = new NamespacedKey("chesscraft", "chess_piece");
  private final ChessCraft plugin;
  private final Path stockfishPath;
  private final Path boardsFile;
  private final Path displaysFile;
  private final Map<String, ChessBoard> boards;
  private final Map<String, BoardDisplaySettings<?>> displays;
  private final Cache<UUID, PVPChallenge> challenges;
  private final Cache<UUID, Object> pauseProposals;
  private @MonotonicNonNull AutoCpuGames autoCpuGames;

  private BukkitTask particleTask;
  private BukkitTask challengeCleanupTask;
  private BukkitTask idleWatchTask;
  private @Nullable MatchQueue matchQueue;

  public BoardManager(final ChessCraft plugin, final Path stockfishPath) {
    this.plugin = plugin;
    this.stockfishPath = stockfishPath;
    this.boardsFile = plugin.getDataFolder().toPath().resolve("boards.yml");
    this.boards = new ConcurrentHashMap<>();
    this.displaysFile = plugin.getDataFolder().toPath().resolve("displays.yml");
    this.displays = new ConcurrentHashMap<>();
    this.challenges = Caffeine.newBuilder()
      .expireAfterWrite(Duration.ofSeconds(30))
      .removalListener((UUID key, PVPChallenge challenge, RemovalCause cause) -> {
        if (cause != RemovalCause.EXPIRED || challenge == null) {
          return;
        }
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.notifyChallengeTimedOut(challenge));
      })
      .build();
    this.pauseProposals = Caffeine.newBuilder().expireAfterWrite(Duration.ofSeconds(30)).build();
    try {
      Files.createDirectories(this.boardsFile.getParent());
    } catch (final IOException ex) {
      throw new RuntimeException(ex);
    }
  }

  public Cache<UUID, PVPChallenge> challenges() {
    return this.challenges;
  }

  public Cache<UUID, Object> pauseProposals() {
    return this.pauseProposals;
  }

  public Collection<ChessBoard> boards() {
    return this.boards.values();
  }

  public Collection<ChessBoard> activeBoards() {
    return this.boards().stream().filter(ChessBoard::hasGame).toList();
  }

  public void createBoard(
    final String name,
    final World world,
    final Vec3i pos,
    final CardinalDirection facing,
    final int scale
  ) {
    final ChessBoard board = new ChessBoard(
      this.plugin,
      name,
      pos,
      facing,
      scale,
      world.getKey(),
      this.displays(this.plugin.config().defaultDisplays()),
      this.stockfishPath,
      new BoardData.AutoCpuGameSettings(), // users will have to enable auto cpu games in the config file
      BoardData.DEFAULT_SOUND
    );
    this.boards.put(name, board);
    this.saveBoards();
  }

  public void reload() {
    this.close();
    this.load();
  }

  public void setHologramPosition(final ChessBoard board, final @Nullable Location location) {
    this.removeHolograms(board);
    if (location == null) {
      board.hologramPosition(null);
    } else {
      board.hologramPosition(new Vec3d(location.getX(), location.getY(), location.getZ()));
    }
    this.saveBoards();
    if (board.hasGame()) {
      board.game().relocateDisplays();
    } else {
      this.showIdleStatus(board);
    }
  }

  private void removeHolograms(final ChessBoard board) {
    board.clearIdleStatus();
    for (final BoardDisplaySettings<?> settings : board.displays()) {
      final @Nullable Location current = this.displayLocation(board, settings);
      if (current != null) {
        this.removeMarkedDisplays(current);
      }
    }
  }

  private void showIdleStatus(final ChessBoard board) {
    board.clearIdleStatus();
    for (final BoardDisplaySettings<?> settings : board.displays()) {
      if (settings instanceof BoardStatusSettings status) {
        final BoardBoundUpdatingText text = status.getOrCreateState(this.plugin, board);
        text.ensureSpawned();
        text.updateNow();
        board.idleStatus(text);
        return;
      }
    }
  }

  private @Nullable Location displayLocation(final ChessBoard board, final BoardDisplaySettings<?> settings) {
    if (settings instanceof BoardStatusSettings status) {
      return status.location(board);
    }
    if (settings instanceof MessageLogSettings log) {
      return log.location(board);
    }
    return null;
  }

  private void removeMarkedDisplays(final Location location) {
    for (final Entity entity : location.getWorld().getNearbyEntities(location, 0.6, 0.6, 0.6)) {
      if (entity instanceof TextDisplay display
        && display.getPersistentDataContainer().has(new NamespacedKey("chesscraft", "text_display"), PersistentDataType.BYTE)) {
        display.remove();
      }
    }
  }

  public void deleteBoard(final String board) {
    final ChessBoard remove = this.boards.remove(board);
    if (remove == null) {
      throw new IllegalArgumentException(board);
    }
    if (remove.hasGame()) {
      remove.endGame(true, true);
    } else {
      remove.pieceHandler().removeFromWorld(remove, remove.world());
    }
    this.removeHolograms(remove);
    this.saveBoards();
  }

  public ChessBoard board(final String name) {
    return this.boards.get(name);
  }

  public void load() {
    this.loadDisplays();
    this.saveDisplays();
    this.loadBoards();
    this.saveBoards();
    this.plugin.getServer().getScheduler().runTask(this.plugin, this::restoreLastResults);
    this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
    this.particleTask = this.plugin.getServer().getScheduler().runTaskTimer(
      this.plugin,
      () -> this.activeBoards().forEach(board -> board.game().displayParticles()),
      0L,
      5L
    );
    this.autoCpuGames = AutoCpuGames.start(this.plugin, this);
    this.challengeCleanupTask = this.plugin.getServer().getScheduler().runTaskTimer(
      this.plugin,
      () -> {
        this.challenges.cleanUp();
        this.pauseProposals.cleanUp();
      },
      20L,
      20L
    );
    this.idleWatchTask = this.plugin.getServer().getScheduler().runTaskTimer(
      this.plugin,
      this::checkIdleGames,
      20L,
      20L
    );
  }

  public void matchQueue(final MatchQueue matchQueue) {
    this.matchQueue = matchQueue;
  }

  public void onBoardFreed(final ChessBoard board) {
    if (this.boards.containsValue(board) && !board.hasGame()) {
      board.reset(false);
    }
    if (this.matchQueue != null) {
      this.matchQueue.onBoardFreed(board);
    }
  }

  private void checkIdleGames() {
    final long timeout = this.plugin.config().idleTimeoutMinutes() * 60_000L;
    for (final ChessBoard board : List.copyOf(this.activeBoards())) {
      final ChessGame game = board.game();
      if (game.cpuVsCpu()) {
        continue;
      }
      if (game.offlineExpired(timeout)) {
        this.cancelStuckGame(board, true);
      } else if (game.idleExpired(timeout)) {
        this.cancelStuckGame(board, false);
      }
    }
  }

  public void cancelStuckGame(final ChessBoard board, final boolean offline) {
    if (!board.hasGame()) {
      return;
    }
    final ChessGame game = board.game();
    game.recordHologram(offline ? "offline" : "idle", "", "");
    board.endGameAndWait();
    board.reset(false);
    game.audience().sendMessage(offline
      ? this.plugin.config().messages().offlineTimeout(board.name())
      : this.plugin.config().messages().idleTimeout(board.name()));
  }

  private void loadBoards() {
    final Map<String, BoardData> read = ConfigHelper.loadConfig(new TypeToken<Map<String, BoardData>>() {}, this.boardsFile, HashMap::new);
    read.forEach((key, data) -> {
      final ChessBoard board = new ChessBoard(
        this.plugin,
        key,
        data.position,
        data.facing,
        data.scale,
        data.dimension,
        this.displays(data.displays),
        this.stockfishPath,
        data.autoCpuGame,
        data.moveSound
      );
      board.hologramPosition(data.hologramPosition);
      if (data.lastResultHeadline != null && data.lastResultWhite != null && data.lastResultBlack != null) {
        board.lastResult(new ChessBoard.LastResult(
          data.lastResultHeadline,
          data.lastResultWhite,
          data.lastResultBlack,
          data.lastResultEndedAt,
          data.lastResultKey,
          data.lastResultWinner,
          data.lastResultLoser
        ));
      }
      this.boards.put(key, board);
    });
    if (this.plugin.config().pieces().mode() == xyz.jpenilla.chesscraft.config.PieceOptions.Mode.ARMOR_STAND) {
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        for (final ChessBoard board : this.boards.values()) {
          if (board.hasGame()) {
            continue;
          }
          try {
            board.pieceHandler().applyToWorld(board, xyz.jpenilla.chesscraft.data.Fen.STARTING_FEN, board.world());
          } catch (final RuntimeException ex) {
            this.plugin.getLogger().warning("Could not place armor stand pieces for " + board.name() + ": " + ex.getMessage());
          }
        }
      });
    }
  }

  private List<? extends BoardDisplaySettings<?>> displays(final Collection<String> names) {
    return names.stream().map(this.displays::get).filter(Objects::nonNull).toList();
  }

  public void close() {
    this.autoCpuGames.close();
    this.autoCpuGames = null;
    this.particleTask.cancel();
    this.particleTask = null;
    if (this.challengeCleanupTask != null) {
      this.challengeCleanupTask.cancel();
      this.challengeCleanupTask = null;
    }
    if (this.idleWatchTask != null) {
      this.idleWatchTask.cancel();
      this.idleWatchTask = null;
    }
    if (this.matchQueue != null) {
      this.matchQueue.close();
    }
    HandlerList.unregisterAll(this);
    this.boards.forEach((name, board) -> {
      if (board.hasGame()) {
        if (board.game().cpuVsCpu()) {
          final ChessGame game = board.game();
          game.recordHologram("cancelled", "", "");
          board.endGameAndWait();
          game.audience().sendMessage(this.plugin.config().messages().matchCancelled());
        } else {
          this.pauseMatch(board);
        }
      }
      if (board.pieceHandler() instanceof PieceHandler.ArmorStandPiece) {
        try {
          board.pieceHandler().removeFromWorld(board, board.world());
        } catch (final RuntimeException ex) {
          this.plugin.getLogger().warning("Could not remove armor stand pieces for " + board.name() + ": " + ex.getMessage());
        }
      }
      board.clearIdleStatus();
      board.animationExecutor().cancel();
    });
    this.saveBoards();
    this.boards.clear();
    this.displays.clear();
  }

  public void persistBoards() {
    this.saveBoards();
  }

  public void refreshHolograms() {
    for (final ChessBoard board : this.boards.values()) {
      try {
        if (board.hasGame()) {
          board.game().refreshDisplays();
        } else if (board.idleStatus() != null || board.lastResult() != null) {
          this.showIdleStatus(board);
        }
      } catch (final RuntimeException ex) {
        this.plugin.getLogger().warning("Could not refresh the hologram for " + board.name() + ": " + ex.getMessage());
      }
    }
  }

  private void restoreLastResults() {
    for (final ChessBoard board : this.boards.values()) {
      if (!board.hasGame() && board.lastResult() != null) {
        try {
          this.showIdleStatus(board);
        } catch (final RuntimeException ex) {
          this.plugin.getLogger().warning("Could not restore the last result hologram for " + board.name() + ": " + ex.getMessage());
        }
      }
    }
  }

  private void saveBoards() {
    final Map<String, BoardData> collect = this.boards.values().stream()
      .map(b -> Map.entry(b.name(), new BoardData(
        b.worldKey(),
        b.loc(),
        b.facing(),
        b.scale(),
        b.displays().stream()
          .map(this::nameOf)
          .filter(Objects::nonNull)
          .toList(),
        b.autoCpuGame(),
        b.hologramPosition(),
        b.lastResult()
      )))
      .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    ConfigHelper.saveConfig(this.boardsFile, new TypeToken<>() {}, collect);
  }

  private @Nullable String nameOf(final BoardDisplaySettings<?> display) {
    return this.displays.entrySet().stream().filter(it -> it.getValue() == display).findFirst().map(Map.Entry::getKey).orElse(null);
  }

  private void loadDisplays() {
    final Map<String, BoardDisplaySettings<?>> read = ConfigHelper.loadConfig(
      new TypeToken<>() {},
      this.displaysFile,
      () -> Map.of(
        "log", new MessageLogSettings(),
        "status", new BoardStatusSettings(),
        "position-labels", new PositionLabelSettings()
      )
    );
    this.displays.putAll(read);
  }

  private void saveDisplays() {
    ConfigHelper.saveConfig(this.displaysFile, new TypeToken<>() {}, this.displays);
  }

  public void pauseMatch(final ChessBoard board) {
    final ChessGame game = board.game();
    game.recordHologram("paused", "", "");
    final GameState state = game.snapshotState(null);
    this.plugin.matchTimes().save(game.id(), game.matchElapsedMillis());
    board.endGame(false, true, false);
    this.plugin.database().saveMatch(state, false);
    game.audience().sendMessage(this.plugin.config().messages().pausedMatch());
  }

  public long matchElapsed(final UUID matchId) {
    return this.plugin.matchTimes().elapsed(matchId);
  }

  public boolean inGame(final Player player) {
    return this.boards.values().stream().anyMatch(board -> board.hasGame() && board.game().hasPlayer(player));
  }

  @EventHandler
  public void interact(final PlayerInteractEvent event) {
    if (event.getHand() != EquipmentSlot.HAND) {
      return;
    }
    if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
      final Block clicked = Objects.requireNonNull(event.getClickedBlock());
      for (final ChessBoard board : this.activeBoards()) {
        if (board.handleInteract(event.getPlayer(), clicked.getX(), clicked.getY(), clicked.getZ())) {
          event.setCancelled(true);
          return;
        }
      }
    } else if (event.getAction() != Action.RIGHT_CLICK_AIR) {
      return;
    }
    this.lookAndClick(event, event.getPlayer());
  }

  private void lookAndClick(final Cancellable event, final Player player) {
    if (!this.plugin.config().lookAndClickMoves()) {
      return;
    }
    for (final ChessBoard board : this.activeBoards()) {
      if (!board.game().hasPlayer(player)) {
        continue;
      }
      if (!this.plugin.matchFlight().withinRadius(player, board)) {
        continue;
      }
      final double reach = Math.max(16.0, this.plugin.matchFlight().radius(board) + 8.0);
      final BoardPosition square = board.squareAlongLook(player.getEyeLocation(), player.getEyeLocation().getDirection(), reach);
      if (square == null) {
        continue;
      }
      board.game().handleInteract(player, square);
      event.setCancelled(true);
      return;
    }
  }

  @EventHandler
  public void chatMove(final AsyncChatEvent event) {
    final String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
    final String[] squares = parseChatMove(text);
    if (squares == null) {
      return;
    }
    final Player player = event.getPlayer();
    ChessBoard playing = null;
    for (final ChessBoard board : this.activeBoards()) {
      if (board.game().hasPlayer(player)) {
        playing = board;
        break;
      }
    }
    if (playing == null) {
      return;
    }
    event.setCancelled(true);
    final ChessBoard board = playing;
    this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
      if (player.isOnline() && board.hasGame() && board.game().hasPlayer(player)) {
        board.game().playChatMove(player, squares[0], squares[1]);
      }
    });
  }

  static String @Nullable [] parseChatMove(final String text) {
    final java.util.regex.Matcher matcher = CHAT_MOVE.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    return new String[] {matcher.group(1).toLowerCase(), matcher.group(2).toLowerCase()};
  }

  private static final java.util.regex.Pattern CHAT_MOVE = java.util.regex.Pattern.compile(
    "^([a-hA-H][1-8])\\s*-?\\s*([a-hA-H][1-8])$"
  );

  @EventHandler
  public void interact(final PlayerInteractAtEntityEvent event) {
    if (event.getRightClicked().getType() != EntityType.ARMOR_STAND
      && event.getRightClicked().getType() != EntityType.INTERACTION) {
      return;
    }
    if (!event.getRightClicked().getPersistentDataContainer().has(BoardManager.PIECE_KEY)) {
      return;
    }
    final Location loc = event.getRightClicked().getLocation();
    this.interact(event, loc, event.getPlayer());
  }

  private void interact(final Cancellable event, final Location loc, final Player player) {
    for (final ChessBoard board : this.activeBoards()) {
      int clickY = loc.getBlockY();
      // Armor stands sit below the square so the helmet model can rest on the board.
      if (clickY < board.loc().y() - 1) {
        clickY = board.loc().y();
      }
      if (board.handleInteract(player, loc.getBlockX(), clickY, loc.getBlockZ())) {
        event.setCancelled(true);
        return;
      }
    }
  }

  @EventHandler
  public void join(final PlayerJoinEvent event) {
    for (final ChessBoard board : this.activeBoards()) {
      if (board.game().hasPlayer(event.getPlayer())) {
        board.game().markOnline(event.getPlayer().getUniqueId());
        this.plugin.matchFlight().grantIfStillPlaying(event.getPlayer());
      }
    }
    this.plugin.matchFlight().restoreIfSaved(event.getPlayer());
  }

  @EventHandler
  public void quit(final PlayerQuitEvent event) {
    this.plugin.matchFlight().restore(event.getPlayer());
    for (final ChessBoard board : this.activeBoards()) {
      final ChessGame game = board.game();
      if (game.hasPlayer(event.getPlayer())) {
        game.markOffline(event.getPlayer().getUniqueId());
        game.audience().sendMessage(this.plugin.config().messages().playerWentOffline(
          event.getPlayer().getName(),
          board.name()
        ));
      }
    }
    if (this.matchQueue != null) {
      this.matchQueue.removePlayer(event.getPlayer().getUniqueId());
    }
    for (final PVPChallenge challenge : List.copyOf(this.challenges.asMap().values())) {
      if (challenge.challenger().equals(event.getPlayer()) || challenge.player().equals(event.getPlayer())) {
        this.notifyChallengeCancelled(challenge, event.getPlayer());
        this.challenges.invalidate(challenge.player().getUniqueId());
      }
    }
    this.pauseProposals.invalidate(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void damage(final HangingBreakEvent event) {
    if (!event.getEntity().getPersistentDataContainer().has(PIECE_KEY)) {
      return;
    }
    event.setCancelled(true);
  }

  @EventHandler
  public void rotate(final PlayerItemFrameChangeEvent event) {
    if (event.getAction() != PlayerItemFrameChangeEvent.ItemFrameChangeAction.ROTATE
      || !event.getItemFrame().getPersistentDataContainer().has(PIECE_KEY)) {
      return;
    }
    event.setCancelled(true);
    this.interact(event, event.getItemFrame().getLocation().toBlockLocation(), event.getPlayer());
  }

  @EventHandler
  public void damage(final EntityDamageByEntityEvent event) {
    if (!(event.getEntity() instanceof ArmorStand || event.getEntity() instanceof ItemFrame)) {
      return;
    }
    final @Nullable String data = event.getEntity().getPersistentDataContainer().get(PIECE_KEY, PersistentDataType.STRING);
    if (data == null) {
      return;
    }
    event.setCancelled(true);
  }

  @EventHandler
  public void manipulate(final PlayerArmorStandManipulateEvent event) {
    if (!event.getRightClicked().getPersistentDataContainer().has(PIECE_KEY)) {
      return;
    }
    event.setCancelled(true);
    this.interact(event, event.getRightClicked().getLocation(), event.getPlayer());
  }

  public void delayAutoCpu(final ChessBoard board) {
    this.autoCpuGames.delay(board);
  }

  private void notifyChallengeTimedOut(final PVPChallenge challenge) {
    if (!this.plugin.isEnabled()) {
      return;
    }
    if (challenge.challenger().isOnline()) {
      challenge.challenger().sendMessage(this.plugin.config().messages().challengeTimedOut());
    }
    if (challenge.player().isOnline()) {
      challenge.player().sendMessage(this.plugin.config().messages().challengeTimedOut());
    }
  }

  private void notifyChallengeCancelled(final PVPChallenge challenge, final Player quitter) {
    if (challenge.challenger().equals(quitter) && challenge.player().isOnline()) {
      challenge.player().sendMessage(this.plugin.config().messages().challengeCancelled());
    } else if (challenge.player().equals(quitter) && challenge.challenger().isOnline()) {
      challenge.challenger().sendMessage(this.plugin.config().messages().opponentOffline(ChessPlayer.offlinePlayer(quitter)));
    }
  }

  @ConfigSerializable
  public static final class BoardData {
    public static final Sound DEFAULT_SOUND = Sound.sound()
      .type(org.bukkit.Sound.ITEM_AXE_STRIP)
      .seed(-5784237514302714804L)
      .source(Sound.Source.BLOCK)
      .build();

    private NamespacedKey dimension = NamespacedKey.minecraft("overworld");
    private Vec3i position = new Vec3i(0, 0, 0);
    private CardinalDirection facing = CardinalDirection.NORTH;
    private int scale = 1;
    private Sound moveSound = DEFAULT_SOUND;
    private List<String> displays = List.of();
    private AutoCpuGameSettings autoCpuGame = new AutoCpuGameSettings();
    private @Nullable Vec3d hologramPosition;
    private @Nullable String lastResultHeadline;
    private @Nullable String lastResultWhite;
    private @Nullable String lastResultBlack;
    private long lastResultEndedAt;
    private @Nullable String lastResultKey;
    private @Nullable String lastResultWinner;
    private @Nullable String lastResultLoser;

    @SuppressWarnings("unused")
    BoardData() {
    }

    BoardData(
      final NamespacedKey dimension,
      final Vec3i position,
      final CardinalDirection facing,
      final int scale,
      final List<String> displays,
      final AutoCpuGameSettings autoCpuGame,
      final @Nullable Vec3d hologramPosition,
      final ChessBoard.@Nullable LastResult lastResult
    ) {
      this.dimension = dimension;
      this.position = position;
      this.facing = facing;
      this.scale = scale;
      this.displays = displays;
      this.autoCpuGame = autoCpuGame;
      this.hologramPosition = hologramPosition;
      if (lastResult != null) {
        this.lastResultHeadline = lastResult.headline();
        this.lastResultWhite = lastResult.whiteName();
        this.lastResultBlack = lastResult.blackName();
        this.lastResultEndedAt = lastResult.endedAtMillis();
        this.lastResultKey = lastResult.headlineKey();
        this.lastResultWinner = lastResult.winnerName();
        this.lastResultLoser = lastResult.loserName();
      }
    }

    @ConfigSerializable
    public static final class AutoCpuGameSettings {
      public boolean enabled = false;
      public double range = 25.00;
      public boolean allowPlayerUse = false;
      public int moveDelay = 4;
      public int whiteElo = 1800;
      public int blackElo = 2200;

      public boolean cpuGamesOnly() {
        return this.enabled && !this.allowPlayerUse;
      }
    }
  }

  private static final class AutoCpuGames {
    private final Cache<String, Object> delay = Caffeine.newBuilder()
      .expireAfterWrite(Duration.ofSeconds(10))
      .build();
    private final ConcurrentHashMap<String, Runnable> taskMap = new ConcurrentHashMap<>();
    private final BukkitTask mainTask;
    private final BukkitTask asyncTask;

    static AutoCpuGames start(final ChessCraft plugin, final BoardManager boardManager) {
      return new AutoCpuGames(plugin, boardManager);
    }

    private AutoCpuGames(final ChessCraft plugin, final BoardManager boardManager) {
      this.mainTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
        for (final Map.Entry<String, ChessBoard> e : boardManager.boards.entrySet()) {
          final ChessBoard board = e.getValue();
          if (!board.autoCpuGame().enabled) {
            continue;
          }
          final String name = e.getKey();
          final Collection<Player> nearby = board.toWorld(new BoardPosition(3, 3)).toLocation(board.world())
            .getNearbyPlayers(board.autoCpuGame().range);
          this.taskMap.put(name, () -> {
            if (!nearby.isEmpty() && board.hasGame()) {
              // delay between automatic matches for effect
              this.delay.put(board.name(), new Object());
            } else if (nearby.isEmpty() && board.hasGame()) {
              final ChessGame game = board.game();
              if (game.cpuVsCpu()) {
                game.recordHologram("cancelled", "", "");
                board.endGameAndWait();
                game.audience().sendMessage(plugin.config().messages().matchCancelled());
                // don't delay after match is cancelled due to no nearby players
                this.delay.invalidate(board.name());
              }
            } else if (!nearby.isEmpty()) {
              if (this.delay.getIfPresent(board.name()) == null) {
                // TODO - time control support?
                board.startCpuGame(board.autoCpuGame().moveDelay, board.autoCpuGame().whiteElo, board.autoCpuGame().blackElo, null);
              }
            }
          });
        }
      }, 20L, 20L);

      // don't let the task run multiple times at once even if an execution takes longer than the period
      final Semaphore permit = new Semaphore(1);

      // don't block main with endGameAndWait
      this.asyncTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
        if (!permit.tryAcquire()) {
          return;
        }
        try {
          for (final String name : boardManager.boards.keySet()) {
            final @Nullable Runnable task = this.taskMap.remove(name);
            if (task != null) {
              task.run();
            }
          }
        } finally {
          permit.release();
        }
      }, 20L, 5L);
    }

    void close() {
      this.mainTask.cancel();
      this.asyncTask.cancel();
    }

    void delay(final ChessBoard board) {
      this.delay.put(board.name(), new Object());
    }
  }
}
