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

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.config.ConfigHelper;

public final class MatchTimes {
  private final Path file;
  private final Map<String, Long> elapsed = new LinkedHashMap<>();

  public MatchTimes(final ChessCraft plugin) {
    this.file = plugin.getDataFolder().toPath().resolve("match-times.yml");
    final Stored stored = ConfigHelper.loadConfig(Stored.class, this.file);
    if (stored.elapsed != null) {
      this.elapsed.putAll(stored.elapsed);
    }
  }

  public long elapsed(final UUID matchId) {
    return this.elapsed.getOrDefault(matchId.toString(), 0L);
  }

  public void save(final UUID matchId, final long elapsedMillis) {
    this.elapsed.put(matchId.toString(), Math.max(0L, elapsedMillis));
    this.write();
  }

  public void remove(final UUID matchId) {
    if (this.elapsed.remove(matchId.toString()) != null) {
      this.write();
    }
  }

  private void write() {
    final Stored stored = new Stored();
    stored.elapsed = new LinkedHashMap<>(this.elapsed);
    ConfigHelper.saveConfig(this.file, stored);
  }

  @ConfigSerializable
  public static final class Stored {
    private Map<String, Long> elapsed = new LinkedHashMap<>();
  }
}
