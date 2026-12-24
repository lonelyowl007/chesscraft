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
package xyz.jpenilla.chesscraft.config;

import java.nio.file.Path;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import xyz.jpenilla.chesscraft.ChessCraft;

public final class LanguageStore {
  private final Path file;
  private boolean dutch;

  public LanguageStore(final ChessCraft plugin) {
    this.file = plugin.getDataFolder().toPath().resolve("language.yml");
    final Stored stored = ConfigHelper.loadConfig(Stored.class, this.file);
    this.dutch = stored.dutch();
    ConfigHelper.saveConfig(this.file, stored);
  }

  public boolean dutch() {
    return this.dutch;
  }

  public void reload() {
    final Stored stored = ConfigHelper.loadConfig(Stored.class, this.file);
    this.dutch = stored.dutch();
  }

  public void dutch(final boolean dutch) {
    this.dutch = dutch;
    final Stored stored = new Stored();
    stored.language = dutch ? "dutch" : "english";
    ConfigHelper.saveConfig(this.file, stored);
  }

  @ConfigSerializable
  public static final class Stored {
    private String language = "english";

    public Stored() {
    }

    boolean dutch() {
      return "dutch".equalsIgnoreCase(this.language) || "nl".equalsIgnoreCase(this.language) || "nederlands".equalsIgnoreCase(this.language);
    }
  }
}
