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
package xyz.jpenilla.chesscraft.display.settings;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessCraft;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.config.Messages;
import xyz.jpenilla.chesscraft.data.Vec3d;
import xyz.jpenilla.chesscraft.data.piece.PieceColor;
import xyz.jpenilla.chesscraft.display.BoardBoundUpdatingText;
import xyz.jpenilla.chesscraft.util.OptionTagResolver;
import xyz.jpenilla.chesscraft.util.TimeUtil;
import xyz.jpenilla.chesscraft.util.Util;

@ConfigSerializable
public final class BoardStatusSettings extends AbstractDisplaySettings.WithTransformation<BoardBoundUpdatingText> {
  private List<String> gameText = List.of(
    "<b>Chess Board <board_name>",
    "<white>♚</white><white_displayname> <i><gray>vs</i> <black>♚</black><black_displayname>",
    "Current move: <current_move_color>♚</current_move_color><current_move_displayname>",
    "<time_control:'<white>♚</white><white_time> <gray>|</gray> <black>♚</black><black_time>':'<green>No time controls.'>"
  );
  private List<String> noGameText = List.of(
    "<b>Chess Board <board_name>",
    "<green>No active game."
  );
  private long updateRate = 10;
  private static final List<String> DUTCH_GAME = List.of(
    "<b>Schaakbord <board_name>",
    "<white>♚</white><white_displayname> <i><gray>tegen</i> <black>♚</black><black_displayname>",
    "Aan zet: <current_move_color>♚</current_move_color><current_move_displayname>",
    "<time_control:'<white>♚</white><white_time> <gray>|</gray> <black>♚</black><black_time>':'<green>Geen klok.'>"
  );
  private static final List<String> DUTCH_IDLE = List.of(
    "<b>Schaakbord <board_name>",
    "<green>Geen partij bezig."
  );

  public BoardStatusSettings() {
    this.offset = new Vec3d(4, 4.5, -4);
  }

  @Override
  public DisplayType type() {
    return DisplayType.BOARD_STATUS;
  }

  public Location location(final ChessBoard board) {
    if (board.hologramPosition() != null) {
      return board.hologramPosition().toLocation(board.world());
    }
    return this.offsetNudged(board).toLocation(board.world());
  }

  @Override
  public BoardBoundUpdatingText getOrCreateState(final ChessCraft plugin, final ChessBoard board) {
    return new BoardBoundUpdatingText(
      plugin,
      board,
      this.location(board),
      () -> this.text(board, board.hasGame()),
      this.updateRate,
      this
    );
  }

  private List<Component> text(final ChessBoard board, final boolean hasGame) {
    if (board.showingLastResult()) {
      return this.lastResultText(board);
    }
    final TagResolver.Builder tags = TagResolver.builder();
    final boolean dutch = board.plugin().dutch();
    List<String> lines = dutch
      ? (hasGame ? DUTCH_GAME : DUTCH_IDLE)
      : (hasGame ? this.gameText : this.noGameText);
    if (hasGame && board.game().time(board.game().white()) == null) {
      final ArrayList<String> withDuration = new ArrayList<>(lines);
      if (!withDuration.isEmpty()) {
        withDuration.set(
          withDuration.size() - 1,
          dutch ? "<green>Speeltijd: <match_duration>" : "<green>Match time: <match_duration>"
        );
      }
      lines = withDuration;
    }
    if (hasGame) {
      final ChessGame g = board.game();
      tags.resolver(Messages.playerTags(g.white(), "white", g.black(), "black", PieceColor.WHITE));
      tags.resolver(Messages.playerTags(g.player(g.nextMove()), "current_move", g.nextMove()));
      tags.resolver(new OptionTagResolver("time_control", g.time(g.white()) != null));
      if (g.time(g.white()) != null) {
        tags.resolvers(
          Placeholder.unparsed("white_time", g.time(g.white()).timeLeftString()),
          Placeholder.unparsed("black_time", g.time(g.black()).timeLeftString())
        );
      } else {
        tags.resolver(Placeholder.unparsed(
          "match_duration",
          TimeUtil.formatDurationClock(Duration.ofMillis(g.matchElapsedMillis()), TimeUtil.ClockFormatMode.TIME)
        ));
      }
    }
    tags.resolver(Placeholder.parsed("board_name", board.name()));
    final TagResolver builtTags = tags.build();
    return lines.stream().map(t -> MiniMessage.miniMessage().deserialize(t, builtTags)).toList();
  }

  private List<Component> lastResultText(final ChessBoard board) {
    final ChessBoard.LastResult result = board.lastResult();
    if (result == null) {
      return this.text(board, false);
    }
    final String headline = result.headlineKey() == null
      ? result.headline()
      : board.plugin().config().messages().hologramHeadline(
        result.headlineKey(),
        result.winnerName() == null ? "" : result.winnerName(),
        result.loserName() == null ? "" : result.loserName()
      );
    final TagResolver tags = TagResolver.resolver(
      Placeholder.parsed("board_name", board.name()),
      Placeholder.unparsed("headline", headline),
      Placeholder.unparsed("white_name", result.whiteName()),
      Placeholder.unparsed("black_name", result.blackName())
    );
    final List<String> lines = board.plugin().dutch()
      ? List.of(
        "<b>Schaakbord <board_name>",
        "<gold><headline>",
        "<white><white_name> <gray>tegen <black><black_name>"
      )
      : List.of(
        "<b>Chess Board <board_name>",
        "<gold><headline>",
        "<white><white_name> <gray>vs <black><black_name>"
      );
    return lines.stream().map(t -> MiniMessage.miniMessage().deserialize(t, tags)).toList();
  }

  @Override
  public void gameEnded(final BoardBoundUpdatingText state) {
    state.stopUpdates();
    // Schedule to ensure it runs after last update
    Util.schedule(state.plugin(), () -> {
      state.ensureSpawned();
      state.text(this.text(state.board(), false));
    });
  }

  @Override
  public void remove(final BoardBoundUpdatingText state) {
    state.remove();
  }
}
