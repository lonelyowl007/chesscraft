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
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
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
import xyz.jpenilla.chesscraft.match.MatchActions;
import xyz.jpenilla.chesscraft.util.Permissions;

public final class ChessMenus implements Listener {
  private static final int SIZE = 54;
  private static final int PAGE_SIZE = 45;
  private static final int BACK_SLOT = 45;
  private static final int PREV_SLOT = 48;
  private static final int CLOSE_SLOT = 49;
  private static final int NEXT_SLOT = 50;
  private static final int LEADERBOARD_LIMIT = 200;
  private static final int[] ELO_SLOTS = {10, 11, 12, 13, 14, 15, 16, 22};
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
  private final BedrockMenus bedrockMenus;
  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

  public ChessMenus(final ChessCraft plugin, final MatchActions matchActions) {
    this.plugin = plugin;
    this.matchActions = matchActions;
    this.bedrockMenus = new BedrockMenus(plugin, matchActions);
  }

  public void register() {
    this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
  }

  public void open(final Player player) {
    try {
      if (this.bedrockMenus.openMain(player)) {
        return;
      }
    } catch (final RuntimeException | LinkageError ignored) {
      // Java GUI stays available when Bedrock forms cannot be loaded.
    }
    final Session session = this.session(player);
    session.owner = player.getUniqueId();
    session.resetFlow();
    this.openMain(player);
  }

  public void openMatchHistory(final Player player) {
    if (this.bedrockForm(() -> this.bedrockMenus.openHistory(player))) {
      return;
    }
    final Session session = this.session(player);
    session.owner = player.getUniqueId();
    session.screen = Screen.HISTORY;
    session.page = 0;
    this.plugin.database().queryCompleteMatches(player.getUniqueId()).thenAcceptAsync(matches -> {
      if (!player.isOnline()) {
        return;
      }
      this.sessions.put(player.getUniqueId(), session);
      session.matchHistory = matches;
      this.renderMatchHistory(player, session);
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin)).exceptionally(error -> {
      this.plugin.getLogger().log(Level.WARNING, "Failed to load match history", error);
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        if (player.isOnline()) {
          player.sendMessage(this.plugin.config().messages().noCompleteMatches());
          this.openChallengeMenu(player);
        }
      });
      return null;
    });
  }

  private void renderMatchHistory(final Player player, final Session session) {
    this.sessions.put(player.getUniqueId(), session);
    session.screen = Screen.HISTORY;
    final Inventory inventory = this.create(session, title(this.t("Match History", "Partijgeschiedenis")));
    fill(inventory);
    final List<GameState> matches = session.matchHistory;
    if (matches.isEmpty()) {
      session.page = 0;
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No completed matches", "Geen afgelopen partijen"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("You have not finished a match yet.", "Je hebt nog geen partij uitgespeeld."))
      ));
    } else {
      final int pages = pageCount(matches.size());
      session.page = clampPage(session.page, pages);
      final int start = session.page * PAGE_SIZE;
      final int end = Math.min(start + PAGE_SIZE, matches.size());
      for (int i = start; i < end; i++) {
        inventory.setItem(i - start, historyItem(player, matches.get(i)));
      }
      addPagination(inventory, session.page, pages);
    }
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private ItemStack historyItem(final Player viewer, final GameState match) {
    final boolean viewerWhite = viewer.getUniqueId().equals(match.whiteId());
    final String opponent = viewerWhite
      ? (match.blackCpu() ? this.t("CPU", "Computer") : nameOrUnknown(match.blackId()))
      : (match.whiteCpu() ? this.t("CPU", "Computer") : nameOrUnknown(match.whiteId()));
    final String result = match.result() == null
      ? this.t("Unknown", "Onbekend")
      : plain(match.result().describe(this.plugin.config().messages()));
    final String date = match.lastUpdated() == null ? this.t("Unknown", "Onbekend") : match.lastUpdated().toLocalDateTime().toString().replace('T', ' ');
    final List<String> lines = new ArrayList<>();
    lines.add(this.t("Opponent: ", "Tegenstander: ") + opponent);
    lines.add(this.t("You played as ", "Jij speelde met ") + (viewerWhite ? this.t("White", "wit") : this.t("Black", "zwart")));
    lines.add(this.t("Result: ", "Uitslag: ") + result);
    lines.add(this.t("Date: ", "Datum: ") + date);
    if (match.result() != null && !match.result().noRatingChange()) {
      final int change = viewerWhite ? match.result().whiteEloChange() : match.result().blackEloChange();
      lines.add(this.t("Rating change: ", "Ratingverschil: ") + (change > 0 ? "+" : "") + change);
    }
    lines.add(this.t("Moves: ", "Zetten: ") + match.moves().size());
    if (match.timeControlSettings() != null) {
      lines.add(this.t("Time control: ", "Speeltempo: ") + match.timeControlSettings());
    }
    lines.add(this.t("Match: ", "Partij: ") + match.id());
    return item(
      Material.WRITABLE_BOOK,
      Component.text(this.t("vs ", "tegen ") + opponent, NamedTextColor.YELLOW, TextDecoration.BOLD),
      lore(lines.toArray(String[]::new))
    );
  }

  public void openHelp(final Player player) {
    if (this.bedrockForm(() -> this.bedrockMenus.openHelp(player))) {
      return;
    }
    final Session session = this.session(player);
    session.owner = player.getUniqueId();
    session.screen = Screen.HELP;
    session.page = 0;
    final Inventory inventory = this.create(session, title(this.t("Help", "Help")));
    fill(inventory);
    inventory.setItem(10, item(Material.IRON_SWORD, Component.text("/chess", NamedTextColor.GREEN, TextDecoration.BOLD), lore(this.t("Open this menu.", "Open dit menu."))));
    inventory.setItem(11, item(Material.SKELETON_SKULL, Component.text(this.t("Challenge CPU", "Daag de computer uit"), NamedTextColor.WHITE, TextDecoration.BOLD), lore(this.t("Use Challenge, then Play vs CPU.", "Kies Uitdagen en daarna Speel tegen de computer."))));
    inventory.setItem(12, item(Material.PLAYER_HEAD, Component.text(this.t("Challenge Player", "Daag een speler uit"), NamedTextColor.GREEN, TextDecoration.BOLD), lore(this.t("Use Challenge, then Challenge a Player.", "Kies Uitdagen en daarna Daag een speler uit."))));
    inventory.setItem(13, item(Material.LIME_CONCRETE, Component.text("/chess accept", NamedTextColor.GREEN, TextDecoration.BOLD), lore(this.t("Accept an incoming challenge.", "Accepteer een binnenkomende uitdaging."))));
    inventory.setItem(14, item(Material.RED_CONCRETE, Component.text("/chess deny", NamedTextColor.RED, TextDecoration.BOLD), lore(this.t("Decline an incoming challenge.", "Weiger een binnenkomende uitdaging."))));
    inventory.setItem(15, item(Material.RED_BANNER, Component.text("/chess forfeit", NamedTextColor.RED, TextDecoration.BOLD), lore(this.t("Resign your current match.", "Geef je huidige partij op."))));
    inventory.setItem(16, item(Material.CLOCK, Component.text("/chess pause_match", NamedTextColor.YELLOW, TextDecoration.BOLD), lore(this.t("Pause vs CPU, or propose a pause.", "Pauzeer tegen de computer, of stel een pauze voor."))));
    inventory.setItem(19, item(Material.LIME_DYE, Component.text("/chess accept_pause", NamedTextColor.GREEN, TextDecoration.BOLD), lore(this.t("Accept a pause proposal.", "Accepteer een voorgestelde pauze."))));
    inventory.setItem(20, item(Material.GLOWSTONE_DUST, Component.text("/chess show_legal_moves", NamedTextColor.GOLD, TextDecoration.BOLD), lore(this.t("Toggle highlighted legal moves.", "Zet de markering van geldige zetten aan of uit."))));
    inventory.setItem(21, item(Material.GOLDEN_APPLE, Component.text("/chess next_promotion", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD), lore(this.t("Choose the next promotion piece.", "Kies het stuk voor je volgende promotie."))));
    inventory.setItem(22, item(Material.EXPERIENCE_BOTTLE, Component.text("/chess extend_time", NamedTextColor.AQUA, TextDecoration.BOLD), lore(this.t("Add thinking time while near the board.", "Krijg extra bedenktijd als je bij het bord staat."))));
    inventory.setItem(23, item(Material.BARRIER, Component.text("/chess cancel_queue", NamedTextColor.RED, TextDecoration.BOLD), lore(this.t("Leave the board queue.", "Verlaat de wachtrij van het bord."))));
    inventory.setItem(24, item(Material.WRITABLE_BOOK, Component.text("/chess match_history", NamedTextColor.YELLOW, TextDecoration.BOLD), lore(this.t("Open your match history GUI.", "Open je partijgeschiedenis."))));
    inventory.setItem(25, item(Material.GOLD_INGOT, Component.text(this.t("Leaderboard", "Ranglijst"), NamedTextColor.GOLD, TextDecoration.BOLD), lore(this.t("Open the rankings from /chess.", "Open de ranglijst vanuit /chess."))));
    inventory.setItem(28, item(Material.ENDER_PEARL, Component.text("/chess return_after_match", NamedTextColor.GREEN, TextDecoration.BOLD), lore(this.t("After a duel, return to where you were standing.", "Ga na een duel terug naar waar je stond."))));
    inventory.setItem(29, item(Material.OAK_DOOR, Component.text("/chess stay_after_match", NamedTextColor.YELLOW, TextDecoration.BOLD), lore(this.t("After a duel, stay where you are.", "Blijf na een duel staan waar je bent."))));
    inventory.setItem(30, item(Material.WRITTEN_BOOK, Component.text("/chess language", NamedTextColor.GOLD, TextDecoration.BOLD), lore(this.t("Switch ChessCraft between English and Dutch.", "Zet ChessCraft op Engels of Nederlands."))));
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  public void openBoards(final Player player) {
    if (this.bedrockForm(() -> this.bedrockMenus.openBoards(player))) {
      return;
    }
    final Session session = this.session(player);
    session.owner = player.getUniqueId();
    session.screen = Screen.BOARDS;
    final List<ChessBoard> boards = List.copyOf(this.plugin.boardManager().boards());
    final Inventory inventory = this.create(session, title(this.t("Boards", "Borden")));
    fill(inventory);
    if (boards.isEmpty()) {
      session.page = 0;
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No boards", "Geen borden"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("No chess boards have been created yet.", "Er zijn nog geen schaakborden aangemaakt."))
      ));
    } else {
      final int pages = pageCount(boards.size());
      session.page = clampPage(session.page, pages);
      final int start = session.page * PAGE_SIZE;
      final int end = Math.min(start + PAGE_SIZE, boards.size());
      for (int i = start; i < end; i++) {
        inventory.setItem(i - start, boardInfoItem(boards.get(i)));
      }
      addPagination(inventory, session.page, pages);
    }
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  public void openHologramBoards(final Player player) {
    if (this.bedrockForm(() -> this.bedrockMenus.openHologramBoards(player))) {
      return;
    }
    final Session session = this.session(player);
    session.owner = player.getUniqueId();
    session.screen = Screen.HOLOGRAM_LIST;
    session.page = 0;
    this.renderHologramBoards(player, session);
  }

  private void renderHologramBoards(final Player player, final Session session) {
    session.screen = Screen.HOLOGRAM_LIST;
    final List<ChessBoard> boards = List.copyOf(this.plugin.boardManager().boards());
    final Inventory inventory = this.create(session, title(this.t("Move Hologram", "Hologram verplaatsen")));
    fill(inventory);
    if (boards.isEmpty()) {
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No boards", "Geen borden"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("No chess boards have been created yet.", "Er zijn nog geen schaakborden aangemaakt."))
      ));
    } else {
      final int pages = pageCount(boards.size());
      session.page = clampPage(session.page, pages);
      final int start = session.page * PAGE_SIZE;
      final int end = Math.min(start + PAGE_SIZE, boards.size());
      for (int i = start; i < end; i++) {
        inventory.setItem(i - start, hologramBoardItem(boards.get(i)));
      }
      addPagination(inventory, session.page, pages);
    }
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private ItemStack hologramBoardItem(final ChessBoard board) {
    final String placement = board.hologramPosition() == null
      ? this.t("Above the board", "Boven het bord")
      : board.hologramPosition().x() + ", " + board.hologramPosition().y() + ", " + board.hologramPosition().z();
    return item(
      Material.NAME_TAG,
      Component.text(board.name(), NamedTextColor.AQUA, TextDecoration.BOLD),
      lore(this.t("Hologram: ", "Hologram: ") + placement, this.t("Click to move or reset this hologram.", "Klik om dit hologram te verplaatsen of te resetten."))
    );
  }

  private void openHologramEdit(final Player player, final ChessBoard board) {
    final Session session = this.session(player);
    session.screen = Screen.HOLOGRAM_EDIT;
    session.boardName = board.name();
    final Inventory inventory = this.create(session, title(this.t("Hologram", "Hologram")));
    fill(inventory);
    inventory.setItem(20, item(
      Material.ENDER_PEARL,
      Component.text(this.t("Move hologram here", "Zet hologram hier"), NamedTextColor.GREEN, TextDecoration.BOLD),
      lore(this.t("Place the hologram where you are standing.", "Zet het hologram waar jij staat."), this.t("Stand to the side of the board first.", "Ga eerst naast het bord staan."))
    ));
    inventory.setItem(24, item(
      Material.BARRIER,
      Component.text(this.t("Reset hologram", "Hologram terugzetten"), NamedTextColor.RED, TextDecoration.BOLD),
      lore(this.t("Put the hologram back above the board.", "Zet het hologram terug boven het bord."))
    ));
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private ItemStack boardInfoItem(final ChessBoard board) {
    final boolean inUse = board.hasGame();
    final String players = inUse
      ? plain(board.game().white().name()) + this.t(" vs ", " tegen ") + plain(board.game().black().name())
      : this.t("Nobody", "Niemand");
    return item(
      inUse ? Material.RED_CONCRETE : Material.LIME_CONCRETE,
      Component.text(board.name(), inUse ? NamedTextColor.RED : NamedTextColor.GREEN, TextDecoration.BOLD),
      lore(
        this.t("Board: ", "Bord: ") + board.name(),
        this.t("World: ", "Wereld: ") + board.worldKey().asString(),
        this.t("Location: ", "Locatie: ") + board.loc().x() + ", " + board.loc().y() + ", " + board.loc().z(),
        this.t("Facing: ", "Richting: ") + this.facingName(board),
        inUse ? this.t("Status: In use", "Status: Bezet") : this.t("Status: Free", "Status: Vrij"),
        this.t("Playing: ", "Spelers: ") + players
      )
    );
  }

  private void openMain(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.MAIN;
    session.page = 0;
    final Inventory inventory = this.create(session, title("ChessCraft"));
    fill(inventory);

    final @Nullable ChessBoard currentBoard = this.matchActions.playerBoard(player);
    final @Nullable PVPChallenge incoming = this.matchActions.incomingChallenge(player);
    final @Nullable PVPChallenge outgoing = this.matchActions.outgoingChallenge(player);

    inventory.setItem(4, item(
      Material.BOOK,
      Component.text("ChessCraft", NamedTextColor.GOLD, TextDecoration.BOLD),
      lore(this.t("Choose Challenge or Leaderboard.", "Kies Uitdagen of Ranglijst."))
    ));
    inventory.setItem(20, item(
      Material.IRON_SWORD,
      Component.text(this.t("Challenge", "Uitdagen"), NamedTextColor.GREEN, TextDecoration.BOLD),
      lore(this.t("Play vs CPU or challenge an online player.", "Speel tegen de computer of daag een online speler uit."), this.t("Then pick board, color, strength, and clock.", "Kies daarna bord, kleur, sterkte en klok."))
    ));
    inventory.setItem(24, item(
      Material.GOLD_INGOT,
      Component.text(this.t("Leaderboard", "Ranglijst"), NamedTextColor.GOLD, TextDecoration.BOLD),
      lore(this.t("See who is highest on the server.", "Bekijk wie bovenaan staat op deze server."), this.t("Rank, name, rating, peak, and rated matches.", "Plek, naam, rating, piek en gewaardeerde partijen."))
    ));
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openChallengeMenu(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.CHALLENGE;
    session.page = 0;
    final Inventory inventory = this.create(session, title(this.t("Challenge", "Uitdagen")));
    fill(inventory);

    final @Nullable ChessBoard currentBoard = this.matchActions.playerBoard(player);
    final @Nullable PVPChallenge incoming = this.matchActions.incomingChallenge(player);
    final @Nullable PVPChallenge outgoing = this.matchActions.outgoingChallenge(player);

    inventory.setItem(4, item(
      Material.IRON_SWORD,
      Component.text(this.t("Challenge", "Uitdagen"), NamedTextColor.GREEN, TextDecoration.BOLD),
      lore(this.t("Choose the CPU or an online player.", "Kies de computer of een online speler."))
    ));

    if (incoming != null) {
      inventory.setItem(10, item(
        Material.LIME_CONCRETE,
        Component.text(this.t("Accept Challenge", "Uitdaging accepteren"), NamedTextColor.GREEN, TextDecoration.BOLD),
        lore(
          this.t("From ", "Van ") + incoming.challenger().getName(),
          this.t("Board: ", "Bord: ") + incoming.board().name(),
          this.t("They play as ", "Die speelt met ") + (incoming.challengerColor().name().equals("WHITE") ? this.t("white", "wit") : this.t("black", "zwart"))
        )
      ));
      inventory.setItem(11, item(
        Material.RED_CONCRETE,
        Component.text(this.t("Decline Challenge", "Uitdaging weigeren"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("From ", "Van ") + incoming.challenger().getName())
      ));
    }

    if (outgoing != null) {
      inventory.setItem(13, item(
        Material.CLOCK,
        Component.text(this.t("Challenge Pending", "Uitdaging open"), NamedTextColor.YELLOW, TextDecoration.BOLD),
        lore(
          this.t("Waiting for ", "Wachten op ") + outgoing.player().getName(),
          this.t("Expires in 30 seconds.", "Verloopt over 30 seconden."),
          this.t("They can /chess accept or /chess deny.", "Die kan /chess accept of /chess deny gebruiken.")
        )
      ));
    }

    if (currentBoard != null) {
      inventory.setItem(16, item(
        Material.CHEST,
        Component.text(this.t("Current Match", "Huidige partij"), NamedTextColor.AQUA, TextDecoration.BOLD),
        lore(this.t("Board: ", "Bord: ") + currentBoard.name(), this.t("Forfeit, pause, promotions, and more.", "Opgeven, pauzeren, promoveren en meer."))
      ));
    }

    if (player.hasPermission(Permissions.COMMAND_CHALLENGE_CPU)) {
      inventory.setItem(20, item(
        Material.SKELETON_SKULL,
        Component.text(this.t("Play vs CPU", "Speel tegen de computer"), NamedTextColor.WHITE, TextDecoration.BOLD),
        lore(this.t("Start a match against Stockfish.", "Begin een partij tegen Stockfish."), this.t("Pick a board, color, strength, and clock.", "Kies een bord, kleur, sterkte en klok."))
      ));
    } else {
      inventory.setItem(20, item(
        Material.GRAY_DYE,
        Component.text(this.t("Play vs CPU", "Speel tegen de computer"), NamedTextColor.DARK_GRAY),
        lore(this.t("You do not have permission to challenge the CPU.", "Je mag de computer niet uitdagen."))
      ));
    }

    if (player.hasPermission(Permissions.COMMAND_CHALLENGE_PLAYER)) {
      inventory.setItem(24, item(
        Material.PLAYER_HEAD,
        Component.text(this.t("Challenge a Player", "Daag een speler uit"), NamedTextColor.GREEN, TextDecoration.BOLD),
        lore(this.t("See online players you can invite.", "Bekijk online spelers die je kunt uitdagen."), this.t("They have 30 seconds to accept.", "Ze hebben 30 seconden om te accepteren."))
      ));
    } else {
      inventory.setItem(24, item(
        Material.GRAY_DYE,
        Component.text(this.t("Challenge a Player", "Daag een speler uit"), NamedTextColor.DARK_GRAY),
        lore(this.t("You do not have permission to challenge players.", "Je mag geen spelers uitdagen."))
      ));
    }

    inventory.setItem(29, item(
      Material.ENDER_PEARL,
      Component.text(this.t("Paused Matches", "Gepauzeerde partijen"), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
      lore(this.t("Resume a paused game.", "Hervat een gepauzeerde partij."))
    ));
    inventory.setItem(31, item(
      Material.WRITABLE_BOOK,
      Component.text(this.t("Match History", "Partijgeschiedenis"), NamedTextColor.YELLOW),
      lore(this.t("View your completed matches.", "Bekijk je uitgespeelde partijen."))
    ));
    inventory.setItem(33, item(
      Material.OAK_SIGN,
      Component.text(this.t("Boards", "Borden"), NamedTextColor.GREEN),
      lore(this.t("See every board, who is playing, and whether it is free.", "Bekijk elk bord, wie er speelt en of het vrij is."))
    ));
    inventory.setItem(40, item(
      Material.KNOWLEDGE_BOOK,
      Component.text(this.t("Help", "Help"), NamedTextColor.AQUA),
      lore(this.t("See the player commands you can use.", "Bekijk de commando's die je kunt gebruiken."))
    ));

    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  public void openLeaderboard(final Player player) {
    if (this.bedrockForm(() -> this.bedrockMenus.openLeaderboard(player))) {
      return;
    }
    final Session session = this.session(player);
    session.screen = Screen.LEADERBOARD;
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
            uuid,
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
      this.sessions.put(player.getUniqueId(), session);
      session.leaderboard = entries;
      this.renderLeaderboard(player, session);
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin)).exceptionally(error -> {
      this.plugin.getLogger().log(Level.WARNING, "Failed to load leaderboard", error);
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        if (player.isOnline()) {
          player.sendMessage(net.kyori.adventure.text.Component.text(this.t("Could not load the leaderboard.", "De ranglijst kon niet worden geladen."), NamedTextColor.RED));
          this.openMain(player);
        }
      });
      return null;
    });
  }

  private void renderLeaderboard(final Player player, final Session session) {
    this.sessions.put(player.getUniqueId(), session);
    session.screen = Screen.LEADERBOARD;
    final Inventory inventory = this.create(session, title(this.t("Leaderboard", "Ranglijst")));
    fill(inventory);
    final List<LeaderboardEntry> entries = session.leaderboard;
    if (entries.isEmpty()) {
      session.page = 0;
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No rankings yet", "Nog geen ranglijst"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("Nobody has finished a rated match.", "Nog niemand heeft een gewaardeerde partij uitgespeeld."), this.t("Play a rated PvP game to appear here.", "Speel een gewaardeerde partij tegen een speler om hier te komen."))
      ));
    } else {
      final int pages = pageCount(entries.size());
      session.page = clampPage(session.page, pages);
      final int start = session.page * PAGE_SIZE;
      final int end = Math.min(start + PAGE_SIZE, entries.size());
      for (int i = start; i < end; i++) {
        inventory.setItem(i - start, leaderboardItem(entries.get(i)));
      }
      addPagination(inventory, session.page, pages);
    }
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openMatchMenu(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.MATCH;
    final @Nullable ChessBoard board = this.matchActions.playerBoard(player);
    if (board == null) {
      player.sendMessage(this.plugin.config().messages().mustBeInMatch());
      this.openChallengeMenu(player);
      return;
    }
    final Inventory inventory = this.create(session, title(this.t("Current Match", "Huidige partij")));
    fill(inventory);
    final ChessGame game = board.game();
    inventory.setItem(4, item(
      Material.CHEST,
      Component.text(this.t("Match on ", "Partij op ") + board.name(), NamedTextColor.AQUA, TextDecoration.BOLD),
      lore(
        plain(game.white().name()) + this.t(" vs ", " tegen ") + plain(game.black().name()),
        this.t("Right-click pieces on the board to move.", "Klik met rechts op stukken op het bord om te zetten."),
        this.t("Or type a move in chat, such as h4h5.", "Of typ een zet in de chat, zoals h4h5.")
      )
    ));
    inventory.setItem(19, item(
      Material.RED_BANNER,
      Component.text(this.t("Forfeit", "Opgeven"), NamedTextColor.RED, TextDecoration.BOLD),
      lore(this.t("Resign this match.", "Geef deze partij op."))
    ));
    inventory.setItem(21, item(
      Material.CLOCK,
      Component.text(this.t("Pause Match", "Partij pauzeren"), NamedTextColor.YELLOW, TextDecoration.BOLD),
      lore(
        this.t("Pause vs CPU immediately.", "Tegen de computer pauzeer je meteen."),
        this.t("Vs a player, they must accept the pause.", "Tegen een speler moet de ander de pauze accepteren."),
        this.t("The board becomes free. Resume later from Paused Matches.", "Het bord wordt vrij. Hervat later via Gepauzeerde partijen.")
      )
    ));
    if (this.plugin.boardManager().pauseProposals().getIfPresent(player.getUniqueId()) != null) {
      inventory.setItem(23, item(
        Material.LIME_DYE,
        Component.text(this.t("Accept Pause", "Pauze accepteren"), NamedTextColor.GREEN, TextDecoration.BOLD),
        lore(this.t("Your opponent proposed a pause.", "Je tegenstander wil pauzeren."))
      ));
    }
    inventory.setItem(25, item(
      Material.GLOWSTONE_DUST,
      Component.text(this.t("Toggle Legal Moves", "Geldige zetten tonen"), NamedTextColor.GOLD),
      lore(this.t("Show or hide highlighted legal moves.", "Toon of verberg gemarkeerde geldige zetten."))
    ));
    inventory.setItem(31, item(
      Material.GOLDEN_APPLE,
      Component.text(this.t("Next Promotion", "Volgende promotie"), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
      lore(this.t("Choose the piece for your next promotion.", "Kies het stuk voor je volgende promotie."))
    ));
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openPromotionMenu(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.PROMOTION;
    final Inventory inventory = this.create(session, title(this.t("Next Promotion", "Volgende promotie")));
    fill(inventory);
    inventory.setItem(20, item(Material.GOLDEN_SWORD, Component.text(this.t("Queen", "Dame"), NamedTextColor.GOLD, TextDecoration.BOLD), lore(this.t("Default promotion.", "Standaardpromotie."))));
    inventory.setItem(21, item(Material.IRON_AXE, Component.text(this.t("Rook", "Toren"), NamedTextColor.WHITE, TextDecoration.BOLD), lore(this.t("Promote to a rook.", "Promoveer tot toren."))));
    inventory.setItem(23, item(Material.IRON_HORSE_ARMOR, Component.text(this.t("Knight", "Paard"), NamedTextColor.GRAY, TextDecoration.BOLD), lore(this.t("Promote to a knight.", "Promoveer tot paard."))));
    inventory.setItem(24, item(Material.BLAZE_ROD, Component.text(this.t("Bishop", "Loper"), NamedTextColor.YELLOW, TextDecoration.BOLD), lore(this.t("Promote to a bishop.", "Promoveer tot loper."))));
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openPlayerList(final Player player) {
    if (this.plugin.boardManager().inGame(player)) {
      player.sendMessage(this.plugin.config().messages().alreadyInGame());
      this.openChallengeMenu(player);
      return;
    }
    final Session session = this.session(player);
    session.mode = Mode.PLAYER;
    session.screen = Screen.PLAYER_LIST;
    final List<Player> opponents = onlineOpponents(player);
    final Inventory inventory = this.create(session, title(this.t("Challenge a Player", "Daag een speler uit")));
    fill(inventory);

    if (opponents.isEmpty()) {
      session.page = 0;
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No players online", "Geen spelers online"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("Nobody else is online to challenge.", "Er is niemand anders online om uit te dagen."), this.t("Invite a friend, then open /chess again.", "Nodig een vriend uit en open /chess opnieuw."))
      ));
    } else {
      final int pages = pageCount(opponents.size());
      session.page = clampPage(session.page, pages);
      final int start = session.page * PAGE_SIZE;
      final int end = Math.min(start + PAGE_SIZE, opponents.size());
      for (int i = start; i < end; i++) {
        inventory.setItem(i - start, playerHead(opponents.get(i)));
      }
      addPagination(inventory, session.page, pages);
    }

    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openBoardSelect(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.BOARD;
    final List<ChessBoard> boards = this.matchActions.playableBoards();
    if (boards.isEmpty()) {
      final Inventory inventory = this.create(session, title(this.t("Choose a Board", "Kies een bord")));
      fill(inventory);
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No playable boards", "Geen speelbare borden"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("Every board is occupied or reserved for CPU games.", "Elk bord is bezet of alleen voor computerpartijen."), this.t("Ask an admin to create a board with /chess create_board.", "Vraag een beheerder om een bord te maken met /chess create_board."))
      ));
      inventory.setItem(BACK_SLOT, backItem());
      inventory.setItem(CLOSE_SLOT, closeItem());
      player.openInventory(inventory);
      return;
    }
    if (boards.size() == 1 && session.boardName == null) {
      session.boardName = boards.getFirst().name();
      this.openColorSelect(player);
      return;
    }

    final Inventory inventory = this.create(session, title(this.t("Choose a Board", "Kies een bord")));
    fill(inventory);
    final int pages = pageCount(boards.size());
    session.page = clampPage(session.page, pages);
    final int start = session.page * PAGE_SIZE;
    final int end = Math.min(start + PAGE_SIZE, boards.size());
    for (int i = start; i < end; i++) {
      final ChessBoard board = boards.get(i);
      inventory.setItem(i - start, item(
        Material.TARGET,
        Component.text(board.name(), NamedTextColor.GREEN, TextDecoration.BOLD),
        lore(board.hasGame() ? this.t("In use. Click to join the queue.", "Bezet. Klik om in de wachtrij te gaan.") : this.t("Click to play on this board.", "Klik om op dit bord te spelen."))
      ));
    }
    addPagination(inventory, session.page, pages);
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openColorSelect(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.COLOR;
    final Inventory inventory = this.create(session, title(this.t("Choose Your Color", "Kies je kleur")));
    fill(inventory);
    inventory.setItem(20, item(
      Material.WHITE_CONCRETE,
      Component.text(this.t("White", "Wit"), NamedTextColor.WHITE, TextDecoration.BOLD),
      lore(this.t("You move first.", "Jij zet eerst."))
    ));
    inventory.setItem(22, item(
      Material.LIGHT_GRAY_CONCRETE,
      Component.text(this.t("Random", "Willekeurig"), NamedTextColor.GRAY, TextDecoration.BOLD),
      lore(this.t("Pick white or black at random.", "Kies willekeurig wit of zwart."))
    ));
    inventory.setItem(24, item(
      Material.BLACK_CONCRETE,
      Component.text(this.t("Black", "Zwart"), NamedTextColor.DARK_GRAY, TextDecoration.BOLD),
      lore(this.t("Your opponent moves first.", "Je tegenstander zet eerst."))
    ));
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openEloSelect(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.ELO;
    final Inventory inventory = this.create(session, title(this.t("CPU Strength", "Sterkte van de computer")));
    fill(inventory);
    final int[] cpuElos = this.plugin.engineEloRange().choices();
    for (int i = 0; i < cpuElos.length && i < ELO_SLOTS.length; i++) {
      final int elo = cpuElos[i];
      inventory.setItem(ELO_SLOTS[i], item(
        eloMaterial(elo),
        Component.text(this.t("CPU ", "Computer ") + elo, NamedTextColor.GOLD, TextDecoration.BOLD),
        lore(this.eloLabel(elo), this.t("Click to select this strength.", "Klik om deze sterkte te kiezen."))
      ));
    }
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void openTimeSelect(final Player player) {
    final Session session = this.session(player);
    session.screen = Screen.TIME;
    final Inventory inventory = this.create(session, title(this.t("Time Control", "Speeltempo")));
    fill(inventory);
    inventory.setItem(10, item(
      Material.STRUCTURE_VOID,
      Component.text(this.t("No clock", "Geen klok"), NamedTextColor.GREEN, TextDecoration.BOLD),
      lore(this.t("Unlimited time, same as omitting time control.", "Onbeperkte tijd, hetzelfde als geen speeltempo."))
    ));
    final int[] slots = {11, 12, 13, 14, 15, 16, 21, 23};
    for (int i = 0; i < TIME_CONTROLS.length; i++) {
      final TimeControlSettings time = TIME_CONTROLS[i];
      inventory.setItem(slots[i], item(
        Material.CLOCK,
        Component.text(time.toString(), NamedTextColor.YELLOW, TextDecoration.BOLD),
        lore(this.t("Use this time control.", "Gebruik dit speeltempo."))
      ));
    }
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  public void openPausedMatches(final Player player) {
    if (this.bedrockForm(() -> this.bedrockMenus.openPaused(player))) {
      return;
    }
    final Session session = this.session(player);
    session.screen = Screen.PAUSED;
    session.mode = Mode.RESUME;
    session.page = 0;
    this.plugin.database().queryIncompleteMatches(player.getUniqueId()).thenAcceptAsync(matches -> {
      if (!player.isOnline()) {
        return;
      }
      this.sessions.put(player.getUniqueId(), session);
      session.pausedMatches = matches;
      this.renderPausedMatches(player, session);
    }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin)).exceptionally(error -> {
      this.plugin.getLogger().log(Level.WARNING, "Failed to load paused matches", error);
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
        if (player.isOnline()) {
          player.sendMessage(this.plugin.config().messages().noPausedMatches());
          this.openChallengeMenu(player);
        }
      });
      return null;
    });
  }

  private void renderPausedMatches(final Player player, final Session session) {
    this.sessions.put(player.getUniqueId(), session);
    session.screen = Screen.PAUSED;
    final Inventory inventory = this.create(session, title(this.t("Paused Matches", "Gepauzeerde partijen")));
    fill(inventory);
    final List<GameState> matches = session.pausedMatches;
    if (matches.isEmpty()) {
      inventory.setItem(22, item(
        Material.BARRIER,
        Component.text(this.t("No paused matches", "Geen gepauzeerde partijen"), NamedTextColor.RED, TextDecoration.BOLD),
        lore(this.t("You have no paused games to resume.", "Je hebt geen gepauzeerde partijen om te hervatten."))
      ));
    } else {
      final int pages = pageCount(matches.size());
      session.page = clampPage(session.page, pages);
      final int start = session.page * PAGE_SIZE;
      final int end = Math.min(start + PAGE_SIZE, matches.size());
      for (int i = start; i < end; i++) {
        inventory.setItem(i - start, pausedMatchItem(matches.get(i)));
      }
      addPagination(inventory, session.page, pages);
    }
    inventory.setItem(BACK_SLOT, backItem());
    inventory.setItem(CLOSE_SLOT, closeItem());
    player.openInventory(inventory);
  }

  private void startCpu(final Player player, final Session session) {
    final @Nullable ChessBoard board = this.board(session);
    if (board == null || session.color == null || session.cpuElo == null) {
      this.openChallengeMenu(player);
      return;
    }
    player.closeInventory();
    this.matchActions.challengeCpu(player, board, session.color, session.cpuElo, session.timeControl);
    session.resetFlow();
  }

  private void startPlayerChallenge(final Player player, final Session session) {
    final @Nullable ChessBoard board = this.board(session);
    if (board == null || session.color == null || session.opponentId == null) {
      this.openChallengeMenu(player);
      return;
    }
    final @Nullable Player opponent = Bukkit.getPlayer(session.opponentId);
    player.closeInventory();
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

  private void resumeSelected(final Player player, final Session session) {
    final @Nullable ChessBoard board = this.board(session);
    if (board == null || session.resumeMatchId == null) {
      this.openChallengeMenu(player);
      return;
    }
    player.closeInventory();
    this.matchActions.resumeMatch(player, board, session.resumeMatchId);
    session.resetFlow();
  }

  @EventHandler
  public void onClick(final InventoryClickEvent event) {
    if (!(event.getWhoClicked() instanceof Player player)) {
      return;
    }
    if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) {
      return;
    }
    event.setCancelled(true);
    if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) {
      return;
    }
    if (!holder.owner.equals(player.getUniqueId())) {
      return;
    }
    final Session session = this.sessions.get(player.getUniqueId());
    if (session == null) {
      return;
    }
    this.handleClick(player, session, event.getSlot(), event.getCurrentItem());
  }

  @EventHandler
  public void onDrag(final InventoryDragEvent event) {
    if (event.getInventory().getHolder() instanceof MenuHolder) {
      event.setCancelled(true);
    }
  }

  @EventHandler
  public void onClose(final InventoryCloseEvent event) {
    if (!(event.getPlayer() instanceof Player player)) {
      return;
    }
    if (!(event.getInventory().getHolder() instanceof MenuHolder)) {
      return;
    }
    this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
      if (!player.isOnline()) {
        this.sessions.remove(player.getUniqueId());
        return;
      }
      if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof MenuHolder)) {
        this.sessions.remove(player.getUniqueId());
      }
    });
  }

  @EventHandler
  public void onQuit(final PlayerQuitEvent event) {
    this.sessions.remove(event.getPlayer().getUniqueId());
  }

  private void handleClick(final Player player, final Session session, final int slot, final @Nullable ItemStack clicked) {
    if (clicked == null || clicked.getType().isAir()) {
      return;
    }
    if (slot == CLOSE_SLOT && isClose(clicked)) {
      player.closeInventory();
      return;
    }
    if (slot == BACK_SLOT && isBack(clicked)) {
      this.goBack(player, session);
      return;
    }
    if (slot == PREV_SLOT && clicked.getType() == Material.ARROW) {
      session.page = Math.max(0, session.page - 1);
      this.reopenPaged(player, session);
      return;
    }
    if (slot == NEXT_SLOT && clicked.getType() == Material.ARROW) {
      session.page++;
      this.reopenPaged(player, session);
      return;
    }

    switch (session.screen) {
      case MAIN -> this.clickMain(player, slot);
      case CHALLENGE -> this.clickChallenge(player, session, slot);
      case LEADERBOARD, BOARDS, HISTORY, HELP -> {
      }
      case HOLOGRAM_LIST -> this.clickHologramList(player, session, slot, clicked);
      case HOLOGRAM_EDIT -> this.clickHologramEdit(player, session, slot);
      case MATCH -> this.clickMatch(player, slot);
      case PROMOTION -> this.clickPromotion(player, slot);
      case PLAYER_LIST -> this.clickPlayerList(player, session, slot, clicked);
      case BOARD -> this.clickBoard(player, session, clicked);
      case COLOR -> this.clickColor(player, session, slot);
      case ELO -> this.clickElo(player, session, clicked);
      case TIME -> this.clickTime(player, session, slot);
      case PAUSED -> this.clickPaused(player, session, slot);
    }
  }

  private void clickMain(final Player player, final int slot) {
    switch (slot) {
      case 20 -> this.openChallengeMenu(player);
      case 24 -> {
        this.session(player).page = 0;
        this.openLeaderboard(player);
      }
      default -> {
      }
    }
  }

  private void clickChallenge(final Player player, final Session session, final int slot) {
    switch (slot) {
      case 10 -> {
        if (this.matchActions.incomingChallenge(player) != null) {
          player.closeInventory();
          this.matchActions.accept(player);
        }
      }
      case 11 -> {
        if (this.matchActions.incomingChallenge(player) != null) {
          player.closeInventory();
          this.matchActions.deny(player);
        }
      }
      case 16 -> {
        if (this.matchActions.playerBoard(player) != null) {
          this.openMatchMenu(player);
        }
      }
      case 20 -> {
        if (!player.hasPermission(Permissions.COMMAND_CHALLENGE_CPU)) {
          return;
        }
        if (this.plugin.boardManager().inGame(player)) {
          player.sendMessage(this.plugin.config().messages().alreadyInGame());
          return;
        }
        session.resetFlow();
        session.mode = Mode.CPU;
        session.page = 0;
        this.openBoardSelect(player);
      }
      case 24 -> {
        if (!player.hasPermission(Permissions.COMMAND_CHALLENGE_PLAYER)) {
          return;
        }
        session.resetFlow();
        session.mode = Mode.PLAYER;
        session.page = 0;
        this.openPlayerList(player);
      }
      case 29 -> {
        session.page = 0;
        this.openPausedMatches(player);
      }
      case 31 -> {
        session.page = 0;
        this.openMatchHistory(player);
      }
      case 33 -> {
        session.page = 0;
        this.openBoards(player);
      }
      case 40 -> this.openHelp(player);
      default -> {
      }
    }
  }

  private void clickHologramList(final Player player, final Session session, final int slot, final @Nullable ItemStack clicked) {
    if (clicked == null || clicked.getType() != Material.NAME_TAG || !clicked.hasItemMeta() || clicked.getItemMeta().displayName() == null) {
      return;
    }
    final String name = plain(clicked.getItemMeta().displayName());
    final @Nullable ChessBoard board = this.plugin.boardManager().board(name);
    if (board == null) {
      this.renderHologramBoards(player, session);
      return;
    }
    this.openHologramEdit(player, board);
  }

  private void clickHologramEdit(final Player player, final Session session, final int slot) {
    final @Nullable ChessBoard board = session.boardName == null ? null : this.plugin.boardManager().board(session.boardName);
    if (board == null) {
      this.renderHologramBoards(player, session);
      return;
    }
    if (slot == 20) {
      this.plugin.boardManager().setHologramPosition(board, player.getLocation());
      player.sendMessage(Component.text(this.t("Moved the hologram for ", "Hologram van ") + board.name() + this.t(" to your position.", " staat nu op jouw plek."), NamedTextColor.GREEN));
      this.openHologramEdit(player, board);
      return;
    }
    if (slot == 24) {
      this.plugin.boardManager().setHologramPosition(board, null);
      player.sendMessage(Component.text(this.t("Reset the hologram for ", "Hologram van ") + board.name() + this.t(" above the board.", " staat weer boven het bord."), NamedTextColor.GREEN));
      this.openHologramEdit(player, board);
    }
  }

  private void clickMatch(final Player player, final int slot) {
    switch (slot) {
      case 19 -> {
        player.closeInventory();
        this.matchActions.forfeit(player);
      }
      case 21 -> {
        player.closeInventory();
        this.matchActions.pauseMatch(player);
      }
      case 23 -> {
        player.closeInventory();
        this.matchActions.acceptPause(player);
      }
      case 25 -> {
        this.matchActions.toggleLegalMoves(player);
        this.openMatchMenu(player);
      }
      case 31 -> this.openPromotionMenu(player);
      default -> {
      }
    }
  }

  private void clickPromotion(final Player player, final int slot) {
    final @Nullable PieceType type = switch (slot) {
      case 20 -> PieceType.QUEEN;
      case 21 -> PieceType.ROOK;
      case 23 -> PieceType.KNIGHT;
      case 24 -> PieceType.BISHOP;
      default -> null;
    };
    if (type == null) {
      return;
    }
    player.closeInventory();
    this.matchActions.nextPromotion(player, type);
  }

  private void clickPlayerList(final Player player, final Session session, final int slot, final ItemStack clicked) {
    if (slot >= PAGE_SIZE || clicked.getType() != Material.PLAYER_HEAD) {
      return;
    }
    final List<Player> opponents = onlineOpponents(player);
    final int index = session.page * PAGE_SIZE + slot;
    if (index < 0 || index >= opponents.size()) {
      this.openPlayerList(player);
      return;
    }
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
    session.opponentId = opponent.getUniqueId();
    session.page = 0;
    this.openBoardSelect(player);
  }

  private void clickBoard(final Player player, final Session session, final ItemStack clicked) {
    if (clicked.getType() != Material.TARGET || !clicked.hasItemMeta() || clicked.getItemMeta().displayName() == null) {
      return;
    }
    final String name = plain(clicked.getItemMeta().displayName());
    final @Nullable ChessBoard board = this.plugin.boardManager().board(name);
    if (board == null) {
      this.openBoardSelect(player);
      return;
    }
    session.boardName = board.name();
    if (session.mode == Mode.RESUME) {
      this.resumeSelected(player, session);
      return;
    }
    this.openColorSelect(player);
  }

  private void clickColor(final Player player, final Session session, final int slot) {
    final @Nullable PieceColor color = switch (slot) {
      case 20 -> PieceColor.WHITE;
      case 24 -> PieceColor.BLACK;
      case 22 -> ThreadLocalRandom.current().nextBoolean() ? PieceColor.WHITE : PieceColor.BLACK;
      default -> null;
    };
    if (color == null) {
      return;
    }
    session.color = color;
    if (session.mode == Mode.CPU) {
      this.openEloSelect(player);
    } else {
      this.openTimeSelect(player);
    }
  }

  private void clickElo(final Player player, final Session session, final ItemStack clicked) {
    final String name = clicked.hasItemMeta() && clicked.getItemMeta().displayName() != null
      ? plain(clicked.getItemMeta().displayName())
      : "";
    final String prefix = name.startsWith("Computer ") ? "Computer " : name.startsWith("CPU ") ? "CPU " : null;
    if (prefix == null) {
      return;
    }
    try {
      session.cpuElo = Integer.parseInt(name.substring(prefix.length()));
    } catch (final NumberFormatException ignored) {
      return;
    }
    this.openTimeSelect(player);
  }

  private void clickTime(final Player player, final Session session, final int slot) {
    if (slot == 10) {
      session.timeControl = null;
    } else {
      final int[] slots = {11, 12, 13, 14, 15, 16, 21, 23};
      Integer index = null;
      for (int i = 0; i < slots.length; i++) {
        if (slots[i] == slot) {
          index = i;
          break;
        }
      }
      if (index == null) {
        return;
      }
      session.timeControl = TIME_CONTROLS[index];
    }
    if (session.mode == Mode.CPU) {
      this.startCpu(player, session);
    } else {
      this.startPlayerChallenge(player, session);
    }
  }

  private void clickPaused(final Player player, final Session session, final int slot) {
    if (slot >= PAGE_SIZE) {
      return;
    }
    final int index = session.page * PAGE_SIZE + slot;
    if (index < 0 || index >= session.pausedMatches.size()) {
      return;
    }
    session.resumeMatchId = session.pausedMatches.get(index).id();
    session.page = 0;
    session.boardName = null;
    this.openBoardSelect(player);
  }

  private void goBack(final Player player, final Session session) {
    switch (session.screen) {
      case CHALLENGE, LEADERBOARD -> this.openMain(player);
      case MATCH, PLAYER_LIST, PAUSED, BOARDS, HISTORY, HELP -> this.openChallengeMenu(player);
      case HOLOGRAM_EDIT -> this.renderHologramBoards(player, session);
      case HOLOGRAM_LIST -> player.closeInventory();
      case PROMOTION -> this.openMatchMenu(player);
      case BOARD -> {
        if (session.mode == Mode.PLAYER) {
          this.openPlayerList(player);
        } else if (session.mode == Mode.RESUME) {
          this.renderPausedMatches(player, session);
        } else {
          this.openChallengeMenu(player);
        }
      }
      case COLOR -> {
        session.boardName = null;
        session.page = 0;
        if (this.matchActions.playableBoards().size() <= 1) {
          if (session.mode == Mode.PLAYER) {
            this.openPlayerList(player);
          } else {
            this.openChallengeMenu(player);
          }
        } else {
          this.openBoardSelect(player);
        }
      }
      case ELO -> this.openColorSelect(player);
      case TIME -> {
        if (session.mode == Mode.CPU) {
          this.openEloSelect(player);
        } else {
          this.openColorSelect(player);
        }
      }
      default -> this.openMain(player);
    }
  }

  private void reopenPaged(final Player player, final Session session) {
    switch (session.screen) {
      case PLAYER_LIST -> this.openPlayerList(player);
      case BOARD -> this.openBoardSelect(player);
      case PAUSED -> this.renderPausedMatches(player, session);
      case LEADERBOARD -> this.renderLeaderboard(player, session);
      case BOARDS -> this.openBoards(player);
      case HOLOGRAM_LIST -> this.renderHologramBoards(player, session);
      case HISTORY -> this.renderMatchHistory(player, session);
      default -> this.openMain(player);
    }
  }

  private void runAndClose(final Player player, final String command) {
    player.closeInventory();
    player.performCommand(command);
  }

  private Session session(final Player player) {
    return this.sessions.computeIfAbsent(player.getUniqueId(), id -> {
      final Session session = new Session();
      session.owner = id;
      return session;
    });
  }

  private Inventory create(final Session session, final Component title) {
    final MenuHolder holder = new MenuHolder(session.owner);
    final Inventory inventory = Bukkit.createInventory(holder, SIZE, title);
    holder.inventory = inventory;
    return inventory;
  }

  private @Nullable ChessBoard board(final Session session) {
    return session.boardName == null ? null : this.plugin.boardManager().board(session.boardName);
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

  private ItemStack playerHead(final Player opponent) {
    final ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
    final SkullMeta meta = (SkullMeta) skull.getItemMeta();
    meta.setOwningPlayer(opponent);
    meta.displayName(opponent.displayName().decoration(TextDecoration.ITALIC, false));
    final boolean inGame = this.plugin.boardManager().inGame(opponent);
    meta.lore(lore(
      inGame ? this.t("Already in a match.", "Zit al in een partij.") : this.t("Click to challenge.", "Klik om uit te dagen."),
      this.t("Player: ", "Speler: ") + opponent.getName()
    ));
    skull.setItemMeta(meta);
    return skull;
  }

  private ItemStack leaderboardItem(final LeaderboardEntry entry) {
    final ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
    final SkullMeta meta = (SkullMeta) skull.getItemMeta();
    meta.setOwningPlayer(Bukkit.getOfflinePlayer(entry.uuid()));
    meta.displayName(Component.text("#" + entry.rank() + " " + entry.name(), rankColor(entry.rank()), TextDecoration.BOLD)
      .decoration(TextDecoration.ITALIC, false));
    meta.lore(lore(
      this.t("Rating: ", "Rating: ") + entry.rating(),
      this.t("Peak: ", "Piek: ") + entry.peakRating(),
      this.t("Rated matches: ", "Gewaardeerde partijen: ") + entry.ratedMatches()
    ));
    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
    skull.setItemMeta(meta);
    return skull;
  }

  private static NamedTextColor rankColor(final int rank) {
    return switch (rank) {
      case 1 -> NamedTextColor.GOLD;
      case 2 -> NamedTextColor.WHITE;
      case 3 -> NamedTextColor.RED;
      default -> NamedTextColor.YELLOW;
    };
  }

  private ItemStack pausedMatchItem(final GameState match) {
    final String white = match.whiteCpu() ? this.t("CPU", "Computer") : nameOrUnknown(match.whiteId());
    final String black = match.blackCpu() ? this.t("CPU", "Computer") : nameOrUnknown(match.blackId());
    return item(
      Material.ENDER_PEARL,
      Component.text(white + this.t(" vs ", " tegen ") + black, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
      lore(
        this.t("Match ", "Partij ") + match.id(),
        this.t("Click, then choose a board to resume.", "Klik en kies daarna een bord om te hervatten."),
        this.t("Pieces return to the paused position.", "De stukken gaan terug naar de stand bij de pauze."),
        match.whiteCpu() || match.blackCpu()
          ? this.t("Same players, same side to move.", "Dezelfde spelers, dezelfde kleur aan zet.")
          : this.t("The other player must accept the resume.", "De andere speler moet het hervatten accepteren.")
      )
    );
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

  private void addPagination(final Inventory inventory, final int page, final int pages) {
    if (page > 0) {
      inventory.setItem(PREV_SLOT, item(Material.ARROW, Component.text(this.t("Previous Page", "Vorige pagina"), NamedTextColor.YELLOW), lore(this.t("Page ", "Pagina ") + page + " / " + pages)));
    }
    if (page + 1 < pages) {
      inventory.setItem(NEXT_SLOT, item(Material.ARROW, Component.text(this.t("Next Page", "Volgende pagina"), NamedTextColor.YELLOW), lore(this.t("Page ", "Pagina ") + (page + 2) + " / " + pages)));
    }
  }

  private static void fill(final Inventory inventory) {
    final ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
    for (int i = 0; i < inventory.getSize(); i++) {
      inventory.setItem(i, filler);
    }
  }

  private ItemStack backItem() {
    return item(Material.ARROW, Component.text(this.t("Back", "Terug"), NamedTextColor.YELLOW, TextDecoration.BOLD), lore(this.t("Return to the previous menu.", "Ga terug naar het vorige menu.")));
  }

  private ItemStack closeItem() {
    return item(Material.BARRIER, Component.text(this.t("Close", "Sluiten"), NamedTextColor.RED, TextDecoration.BOLD), lore(this.t("Close this menu.", "Sluit dit menu.")));
  }

  private boolean isBack(final ItemStack item) {
    if (item.getType() != Material.ARROW || !item.hasItemMeta() || item.getItemMeta().displayName() == null) {
      return false;
    }
    final String name = plain(item.getItemMeta().displayName());
    return name.equals("Back") || name.equals("Terug");
  }

  private String t(final String english, final String dutch) {
    return this.plugin.dutch() ? dutch : english;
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

  private static boolean isClose(final ItemStack item) {
    return item.getType() == Material.BARRIER;
  }

  private static ItemStack item(final Material material, final Component name, final List<Component> lore) {
    final ItemStack stack = new ItemStack(material);
    final ItemMeta meta = stack.getItemMeta();
    meta.displayName(name.decoration(TextDecoration.ITALIC, false));
    meta.lore(lore);
    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
    stack.setItemMeta(meta);
    return stack;
  }

  private static List<Component> lore(final String... lines) {
    final List<Component> lore = new ArrayList<>();
    for (final String line : lines) {
      lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
    }
    return lore;
  }

  private static Component title(final String text) {
    return Component.text(text, NamedTextColor.DARK_GREEN, TextDecoration.BOLD);
  }

  private boolean bedrockForm(final BooleanSupplier open) {
    try {
      return open.getAsBoolean();
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }

  private static Material eloMaterial(final int elo) {
    if (elo <= 1400) {
      return Material.WOODEN_SWORD;
    }
    if (elo <= 1600) {
      return Material.STONE_SWORD;
    }
    if (elo <= 1800) {
      return Material.IRON_SWORD;
    }
    if (elo <= 2200) {
      return Material.DIAMOND_SWORD;
    }
    return Material.NETHERITE_SWORD;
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

  private static int pageCount(final int size) {
    return Math.max(1, (int) Math.ceil(size / (double) PAGE_SIZE));
  }

  private static int clampPage(final int page, final int pages) {
    return Math.max(0, Math.min(page, pages - 1));
  }

  private static String plain(final Component component) {
    return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(component);
  }

  private enum Screen {
    MAIN,
    CHALLENGE,
    LEADERBOARD,
    MATCH,
    PROMOTION,
    PLAYER_LIST,
    BOARD,
    COLOR,
    ELO,
    TIME,
    PAUSED,
    BOARDS,
    HISTORY,
    HELP,
    HOLOGRAM_LIST,
    HOLOGRAM_EDIT
  }

  private record LeaderboardEntry(
    int rank,
    UUID uuid,
    String name,
    int rating,
    int peakRating,
    int ratedMatches
  ) {}

  private enum Mode {
    CPU,
    PLAYER,
    RESUME
  }

  private static final class Session {
    private Screen screen = Screen.MAIN;
    private Mode mode = Mode.CPU;
    private int page;
    private @Nullable String boardName;
    private @Nullable UUID opponentId;
    private @Nullable PieceColor color;
    private @Nullable Integer cpuElo;
    private @Nullable TimeControlSettings timeControl;
    private @Nullable UUID resumeMatchId;
    private List<GameState> pausedMatches = List.of();
    private List<LeaderboardEntry> leaderboard = List.of();
    private List<GameState> matchHistory = List.of();
    private UUID owner;

    private void resetFlow() {
      this.mode = Mode.CPU;
      this.page = 0;
      this.boardName = null;
      this.opponentId = null;
      this.color = null;
      this.cpuElo = null;
      this.timeControl = null;
      this.resumeMatchId = null;
      this.pausedMatches = List.of();
      this.leaderboard = List.of();
      this.matchHistory = List.of();
    }
  }

  private static final class MenuHolder implements InventoryHolder {
    private final UUID owner;
    private @Nullable Inventory inventory;

    private MenuHolder(final UUID owner) {
      this.owner = owner;
    }

    @Override
    public Inventory getInventory() {
      return Objects.requireNonNull(this.inventory);
    }
  }
}
