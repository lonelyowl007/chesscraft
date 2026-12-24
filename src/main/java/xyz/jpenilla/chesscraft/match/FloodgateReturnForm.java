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

final class FloodgateReturnForm {
  private FloodgateReturnForm() {
  }

  static boolean available() {
    return FloodgateForms.available();
  }

  static boolean isBedrock(final UUID playerId) {
    return FloodgateForms.isBedrock(playerId);
  }

  static boolean send(
    final UUID playerId,
    final boolean dutch,
    final Consumer<Boolean> choice,
    final Runnable closed
  ) {
    return FloodgateForms.sendReturn(playerId, dutch, choice, closed);
  }
}
