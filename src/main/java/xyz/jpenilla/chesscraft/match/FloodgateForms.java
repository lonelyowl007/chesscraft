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
import java.util.function.IntConsumer;
import org.bukkit.Bukkit;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;
import xyz.jpenilla.chesscraft.ChessCraft;

public final class FloodgateForms {
  private FloodgateForms() {
  }

  public static boolean available() {
    return Bukkit.getPluginManager().isPluginEnabled("floodgate");
  }

  public static boolean isBedrock(final UUID playerId) {
    if (!available()) {
      return false;
    }
    try {
      return FloodgateApi.getInstance().isFloodgatePlayer(playerId);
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
      final SimpleForm.Builder builder = SimpleForm.builder()
        .title(title)
        .content(content);
      for (final String button : buttons) {
        builder.button(button);
      }
      final SimpleForm form = builder
        .validResultHandler(response -> plugin.getServer().getScheduler().runTask(plugin, () -> choice.accept(response.clickedButtonId())))
        .closedOrInvalidResultHandler(() -> {
        })
        .build();
      return FloodgateApi.getInstance().sendForm(playerId, form);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }
}
