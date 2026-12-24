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

import java.nio.file.Path;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;
import org.bstats.bukkit.Metrics;
import org.bukkit.plugin.java.JavaPlugin;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import xyz.jpenilla.chesscraft.command.Commands;
import xyz.jpenilla.chesscraft.config.ConfigHelper;
import xyz.jpenilla.chesscraft.config.LanguageStore;
import xyz.jpenilla.chesscraft.config.MainConfig;
import xyz.jpenilla.chesscraft.db.Database;
import xyz.jpenilla.chesscraft.gui.ChessMenus;
import xyz.jpenilla.chesscraft.match.BedrockPieceNames;
import xyz.jpenilla.chesscraft.match.MatchActions;
import xyz.jpenilla.chesscraft.match.MatchFlight;
import xyz.jpenilla.chesscraft.match.MatchQueue;
import xyz.jpenilla.chesscraft.match.MatchTimes;
import xyz.jpenilla.chesscraft.match.ReturnLocations;
import xyz.jpenilla.chesscraft.util.EngineEloRange;
import xyz.jpenilla.chesscraft.util.StockfishProvider;

public final class ChessCraft extends JavaPlugin {
  private final Deque<Runnable> shutdownTasks = new ConcurrentLinkedDeque<>();
  private BoardManager boardManager;
  private Database database;
  private MatchActions matchActions;
  private MatchQueue matchQueue;
  private MatchFlight matchFlight;
  private ReturnLocations returnLocations;
  private MatchTimes matchTimes;
  private BedrockPieceNames bedrockPieceNames;
  private ChessMenus menus;
  private LanguageStore language;
  private EngineEloRange engineEloRange;
  private @MonotonicNonNull MainConfig config;

  @Override
  public void onEnable() {
    this.language = new LanguageStore(this);
    ChessPlayer.Names.dutch = this.language.dutch();
    this.reloadMainConfig();
    this.database = Database.init(this);
    final Path stockfishPath = new StockfishProvider(this, this.getDataFolder().toPath().resolve("engines"))
      .engine(this.config.stockfishEngine());
    this.engineEloRange = EngineEloRange.detect(stockfishPath, this.config.stockfishEngine(), this.getLogger());
    this.boardManager = new BoardManager(this, stockfishPath);
    this.boardManager.load();
    this.matchActions = new MatchActions(this);
    this.matchQueue = new MatchQueue(this);
    this.matchFlight = new MatchFlight(this);
    this.matchFlight.register();
    this.returnLocations = new ReturnLocations(this);
    this.returnLocations.register();
    this.matchTimes = new MatchTimes(this);
    this.bedrockPieceNames = new BedrockPieceNames(this);
    this.bedrockPieceNames.register();
    this.boardManager.matchQueue(this.matchQueue);
    this.menus = new ChessMenus(this, this.matchActions);
    this.menus.register();
    new Commands(this, this.matchActions, this.menus).register();

    new Metrics(this, 17745);
  }

  @Override
  public void onDisable() {
    if (this.boardManager != null) {
      this.boardManager.close();
    }
    if (this.matchFlight != null) {
      this.matchFlight.close();
    }
    if (this.bedrockPieceNames != null) {
      this.bedrockPieceNames.close();
    }
    if (this.returnLocations != null) {
      this.returnLocations.close();
    }
    while (!this.shutdownTasks.isEmpty()) {
      this.shutdownTasks.poll().run();
    }
    if (this.database != null) {
      this.database.close();
    }
  }

  public BoardManager boardManager() {
    return this.boardManager;
  }

  public MatchActions matchActions() {
    return this.matchActions;
  }

  public MatchQueue matchQueue() {
    return this.matchQueue;
  }

  public MatchFlight matchFlight() {
    return this.matchFlight;
  }

  public ReturnLocations returnLocations() {
    return this.returnLocations;
  }

  public MatchTimes matchTimes() {
    return this.matchTimes;
  }

  public ChessMenus menus() {
    return this.menus;
  }

  public MainConfig config() {
    return this.config;
  }

  public EngineEloRange engineEloRange() {
    return this.engineEloRange;
  }

  public Database database() {
    return this.database;
  }

  public boolean dutch() {
    return this.language != null && this.language.dutch();
  }

  public void dutch(final boolean dutch) {
    this.language.dutch(dutch);
    ChessPlayer.Names.dutch = dutch;
    if (this.config != null) {
      this.config.dutch(dutch);
    }
    if (this.boardManager != null) {
      this.boardManager.refreshHolograms();
    }
  }

  public void saveMainConfig() {
    if (this.config != null) {
      this.saveConfig(this.config);
    }
  }

  public void reloadMainConfig() {
    if (this.language != null) {
      this.language.reload();
    }
    this.config = this.loadConfig();
    this.config.dutch(this.dutch());
    ChessPlayer.Names.dutch = this.dutch();
    this.saveConfig(this.config);
  }

  private MainConfig loadConfig() {
    return ConfigHelper.loadConfig(MainConfig.class, this.configFile());
  }

  private void saveConfig(final MainConfig config) {
    ConfigHelper.saveConfig(this.configFile(), config);
  }

  private Path configFile() {
    return this.getDataFolder().toPath().resolve("config.yml");
  }

  public Deque<Runnable> shutdownTasks() {
    return this.shutdownTasks;
  }
}
