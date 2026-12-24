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

import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

final class FloodgateReturnForm {
  private FloodgateReturnForm() {
  }

  static boolean available() {
    return Bukkit.getPluginManager().isPluginEnabled("floodgate");
  }

  static boolean isBedrock(final UUID playerId) {
    if (!available()) {
      return false;
    }
    try {
      return FloodgateApi.getInstance().isFloodgatePlayer(playerId);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }

  static boolean send(
    final UUID playerId,
    final boolean dutch,
    final Consumer<Boolean> choice,
    final Runnable closed
  ) {
    if (!isBedrock(playerId)) {
      return false;
    }
    try {
      final SimpleForm form = SimpleForm.builder()
        .title(dutch ? "Terug na het duel?" : "Return after the duel?")
        .content(dutch ? "Ga terug naar waar je stond voor de partij, of blijf hier." : "Return to where you were standing before the game, or stay here.")
        .button(dutch ? "Terug" : "Return")
        .button(dutch ? "Blijven" : "Stay")
        .validResultHandler(response -> choice.accept(response.clickedButtonId() == 0))
        .closedOrInvalidResultHandler(closed)
        .build();
      return FloodgateApi.getInstance().sendForm(playerId, form);
    } catch (final RuntimeException | LinkageError ignored) {
      return false;
    }
  }
}
