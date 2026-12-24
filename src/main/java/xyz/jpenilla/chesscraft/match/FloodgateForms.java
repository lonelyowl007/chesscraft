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

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.bukkit.Bukkit;
import xyz.jpenilla.chesscraft.ChessCraft;

public final class FloodgateForms {
  private FloodgateForms() {
  }

  public static boolean available() {
    try {
      return Bukkit.getPluginManager().isPluginEnabled("floodgate");
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }

  public static boolean isBedrock(final UUID playerId) {
    if (!available()) {
      return false;
    }
    try {
      return FloodgateFormBridge.isBedrock(playerId);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }

  public static boolean send(
    final ChessCraft plugin,
    final UUID playerId,
    final String title,
    final String content,
    final List<String> buttons,
    final IntConsumer choice
  ) {
    if (!isBedrock(playerId) || buttons.isEmpty()) {
      return false;
    }
    try {
      return FloodgateFormBridge.send(plugin, playerId, title, content, buttons, choice);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }

  public static boolean sendReturn(
    final UUID playerId,
    final boolean dutch,
    final Consumer<Boolean> choice,
    final Runnable closed
  ) {
    if (!isBedrock(playerId)) {
      return false;
    }
    try {
      return FloodgateFormBridge.sendReturn(playerId, dutch, choice, closed);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }
}
