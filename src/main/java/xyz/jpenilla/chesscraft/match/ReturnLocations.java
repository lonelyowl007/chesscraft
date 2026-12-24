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
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.checkerframework.checker.nullness.qual.Nullable;

import static java.util.Objects.requireNonNull;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.ChessPlayer;

public final class ReturnLocations implements Listener {
  private final ChessCraft plugin;
  private final Map<UUID, SavedSpot> saved = new ConcurrentHashMap<>();
  private final Map<UUID, SavedSpot> pending = new ConcurrentHashMap<>();

  public ReturnLocations(final ChessCraft plugin) {
    this.plugin = plugin;
  }

  public void register() {
    this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
  }

  public void save(final Player player) {
    final Location location = player.getLocation();
    this.saved.put(player.getUniqueId(), SavedSpot.from(location));
  }

  public void saveBoth(final Player first, final Player second) {
    this.save(first);
    this.save(second);
  }

  public void teleportToBoard(final Player player, final Location boardLocation) {
    this.save(player);
    player.teleport(boardLocation);
  }

  public void offerAfterGame(final ChessGame game) {
    if (game.white().isCpu() || game.black().isCpu()) {
      this.discard(game);
      return;
    }
    this.offer(game.white());
    this.offer(game.black());
  }

  public void offerIfIdle(final Player player) {
    if (this.plugin.boardManager().inGame(player)) {
      return;
    }
    final @Nullable SavedSpot spot = this.saved.remove(player.getUniqueId());
    if (spot == null) {
      return;
    }
    this.pending.put(player.getUniqueId(), spot);
    this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.prompt(player));
  }

  public void chooseReturn(final Player player) {
    final @Nullable SavedSpot spot = this.pending.get(player.getUniqueId());
    if (spot == null) {
      player.sendMessage(Component.text(this.t("There is no saved place to return to.", "Er is geen opgeslagen plek om naar terug te gaan."), NamedTextColor.RED));
      return;
    }
    final @Nullable Location destination = spot.toLocation();
    if (destination == null) {
      player.sendMessage(Component.text(this.t("That world is missing, so you were left where you are.", "Die wereld bestaat niet meer, dus je blijft staan waar je bent."), NamedTextColor.RED));
      return;
    }
    if (!safe(destination)) {
      player.sendMessage(Component.text(this.t("That spot is not safe, so you were left where you are.", "Die plek is niet veilig, dus je blijft staan waar je bent."), NamedTextColor.RED));
      return;
    }
    this.pending.remove(player.getUniqueId());
    player.closeInventory();
    player.teleport(destination);
    player.sendMessage(Component.text(this.t("Returned to where you were before the duel.", "Je staat weer waar je stond voor het duel."), NamedTextColor.GREEN));
  }

  public void chooseStay(final Player player) {
    if (this.pending.remove(player.getUniqueId()) == null) {
      player.sendMessage(Component.text(this.t("There is no return choice waiting.", "Er staat geen keuze open om terug te gaan."), NamedTextColor.RED));
      return;
    }
    player.closeInventory();
    player.sendMessage(Component.text(this.t("Staying here.", "Je blijft hier."), NamedTextColor.YELLOW));
  }

  public void clear(final UUID playerId) {
    this.saved.remove(playerId);
    this.pending.remove(playerId);
  }

  public void close() {
    this.saved.clear();
    this.pending.clear();
  }

  @EventHandler
  public void onQuit(final PlayerQuitEvent event) {
    this.clear(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void onClick(final InventoryClickEvent event) {
    if (!(event.getInventory().getHolder() instanceof ReturnHolder)) {
      return;
    }
    event.setCancelled(true);
    if (!(event.getWhoClicked() instanceof Player player)) {
      return;
    }
    if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) {
      return;
    }
    if (event.getSlot() == 11) {
      this.chooseReturn(player);
    } else if (event.getSlot() == 15) {
      this.chooseStay(player);
    }
  }

  @EventHandler
  public void onDrag(final InventoryDragEvent event) {
    if (event.getInventory().getHolder() instanceof ReturnHolder) {
      event.setCancelled(true);
    }
  }

  private void offer(final ChessPlayer player) {
    if (!(player instanceof ChessPlayer.Player chessPlayer)) {
      return;
    }
    final @Nullable Player online = Bukkit.getPlayer(chessPlayer.uuid());
    if (online != null) {
      this.offerIfIdle(online);
    } else {
      this.saved.remove(chessPlayer.uuid());
    }
  }

  private void discard(final ChessGame game) {
    this.discard(game.white());
    this.discard(game.black());
  }

  private void discard(final ChessPlayer player) {
    if (player instanceof ChessPlayer.Player chessPlayer) {
      this.saved.remove(chessPlayer.uuid());
    }
  }

  private void prompt(final Player player) {
    if (!player.isOnline() || !this.pending.containsKey(player.getUniqueId())) {
      return;
    }
    player.sendMessage(Component.text(this.t("The duel is over. Return to where you were standing?", "Het duel is afgelopen. Wil je terug naar waar je stond?"), NamedTextColor.GOLD));
    player.sendMessage(
      Component.text(this.t("[Return]", "[Terug]"), NamedTextColor.GREEN, TextDecoration.BOLD)
        .clickEvent(ClickEvent.runCommand("/chess return_after_match"))
        .append(Component.text("  ", NamedTextColor.GRAY))
        .append(
          Component.text(this.t("[Stay]", "[Blijven]"), NamedTextColor.YELLOW, TextDecoration.BOLD)
            .clickEvent(ClickEvent.runCommand("/chess stay_after_match"))
        )
    );
    if (FloodgateReturnForm.isBedrock(player.getUniqueId())
      && FloodgateReturnForm.send(
        player.getUniqueId(),
        this.plugin.dutch(),
        returning -> this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
          if (!player.isOnline()) {
            return;
          }
          if (returning) {
            this.chooseReturn(player);
          } else {
            this.chooseStay(player);
          }
        }),
        () -> {
        }
      )) {
      return;
    }
    this.openJavaChoice(player);
  }

  private void openJavaChoice(final Player player) {
    final ReturnHolder holder = new ReturnHolder();
    final Inventory inventory = Bukkit.createInventory(holder, 27, Component.text(this.t("Return after the duel?", "Terug na het duel?")));
    holder.inventory = inventory;
    inventory.setItem(11, item(Material.ENDER_PEARL, this.t("Return", "Terug"), NamedTextColor.GREEN, this.t("Go back to where you were standing.", "Ga terug naar waar je stond.")));
    inventory.setItem(15, item(Material.BARRIER, this.t("Stay", "Blijven"), NamedTextColor.YELLOW, this.t("Stay where you are.", "Blijf staan waar je bent.")));
    player.openInventory(inventory);
  }

  private static ItemStack item(
    final Material material,
    final String name,
    final NamedTextColor color,
    final String lore
  ) {
    final ItemStack stack = new ItemStack(material);
    final ItemMeta meta = stack.getItemMeta();
    meta.displayName(Component.text(name, color, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
    meta.lore(java.util.List.of(Component.text(lore, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
    stack.setItemMeta(meta);
    return stack;
  }

  private String t(final String english, final String dutch) {
    return this.plugin.dutch() ? dutch : english;
  }

  private static boolean safe(final Location location) {
    final World world = location.getWorld();
    if (world == null) {
      return false;
    }
    if (location.getY() < world.getMinHeight() || location.getY() + 1 >= world.getMaxHeight()) {
      return false;
    }
    final Block feet = location.getBlock();
    final Block head = feet.getRelative(0, 1, 0);
    if (!feet.isPassable() || !head.isPassable() || hazardous(feet.getType()) || hazardous(head.getType())) {
      return false;
    }
    Block below = feet.getRelative(0, -1, 0);
    for (int i = 0; i < 8; i++) {
      if (below.getY() < world.getMinHeight()) {
        return false;
      }
      if (hazardous(below.getType())) {
        return false;
      }
      if (below.getType().isSolid()) {
        return true;
      }
      below = below.getRelative(0, -1, 0);
    }
    return false;
  }

  private static boolean hazardous(final Material material) {
    return material == Material.LAVA
      || material == Material.FIRE
      || material == Material.SOUL_FIRE
      || material == Material.MAGMA_BLOCK
      || material == Material.CACTUS
      || material == Material.CAMPFIRE
      || material == Material.SOUL_CAMPFIRE
      || material == Material.SWEET_BERRY_BUSH
      || material == Material.WITHER_ROSE
      || material == Material.POWDER_SNOW;
  }

  private record SavedSpot(
    NamespacedKey world,
    double x,
    double y,
    double z,
    float yaw,
    float pitch
  ) {
    static SavedSpot from(final Location location) {
      return new SavedSpot(
        location.getWorld().getKey(),
        location.getX(),
        location.getY(),
        location.getZ(),
        location.getYaw(),
        location.getPitch()
      );
    }

    @Nullable Location toLocation() {
      final @Nullable World world = Bukkit.getWorld(this.world);
      if (world == null) {
        return null;
      }
      return new Location(world, this.x, this.y, this.z, this.yaw, this.pitch);
    }
  }

  private static final class ReturnHolder implements InventoryHolder {
    private @Nullable Inventory inventory;

    @Override
    public Inventory getInventory() {
      return requireNonNull(this.inventory);
    }
  }
}
