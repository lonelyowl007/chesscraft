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

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import xyz.jpenilla.chesscraft.ChessBoard;
import xyz.jpenilla.chesscraft.ChessGame;
import xyz.jpenilla.chesscraft.ChessPlayer;
import xyz.jpenilla.chesscraft.GameState;
import xyz.jpenilla.chesscraft.data.TimeControlSettings;
import xyz.jpenilla.chesscraft.data.piece.Piece;
import xyz.jpenilla.chesscraft.data.piece.PieceColor;
import xyz.jpenilla.chesscraft.data.piece.PieceType;
import xyz.jpenilla.chesscraft.db.Database;
import xyz.jpenilla.chesscraft.util.OptionTagResolver;

import static java.util.Objects.requireNonNull;
import static net.kyori.adventure.text.Component.empty;
import static net.kyori.adventure.text.Component.space;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.format.NamedTextColor.GREEN;
import static net.kyori.adventure.text.format.NamedTextColor.RED;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.parsed;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

@ConfigSerializable
@SuppressWarnings({"FieldMayBeFinal", "FieldCanBeLocal"})
public final class Messages {
  private String checkmate = "<winner_color>♚</winner_color><winner_displayname> <green>beat <loser_color>♚</loser_color></green><loser_displayname><green> by checkmate!";

  public Component checkmate(final ChessPlayer black, final ChessPlayer white, final PieceColor winner) {
    final ChessPlayer win = winner == PieceColor.BLACK ? black : white;
    final ChessPlayer loss = winner == PieceColor.BLACK ? white : black;
    return parse(this.checkmate, winLoseTags(win, loss, winner));
  }

  private String stalemate = "<black>♚</black><black_displayname> <green>ended in a stalemate with <white>♚</white></green><white_displayname><green>!";

  public Component stalemate(final ChessPlayer black, final ChessPlayer white) {
    return parse(this.stalemate, blackWhitePlayerTags(black, white));
  }

  private String drawByRepetition = "<black>♚</black><black_displayname> <green>ended in a draw by repetition with <white>♚</white></green><white_displayname><green>!";

  public Component drawByRepetition(final ChessPlayer black, final ChessPlayer white) {
    return parse(this.drawByRepetition, blackWhitePlayerTags(black, white));
  }

  private String drawByFiftyMoveRule = "<black>♚</black><black_displayname> <green>ended in a draw by the fifty move rule with <white>♚</white></green><white_displayname><green>!";

  public Component drawByFiftyMoveRule(final ChessPlayer black, final ChessPlayer white) {
    return parse(this.drawByFiftyMoveRule, blackWhitePlayerTags(black, white));
  }

  private String forfeit = "<loser_color>♚</loser_color><loser_displayname> <green>forfeited to <winner_color>♚</winner_color></green><winner_displayname><green>!";

  public Component forfeit(final ChessPlayer black, final ChessPlayer white, final PieceColor forfeited) {
    final ChessPlayer win = forfeited == PieceColor.WHITE ? black : white;
    final ChessPlayer loss = forfeited == PieceColor.WHITE ? white : black;
    return parse(this.forfeit, winLoseTags(win, loss, forfeited.other()));
  }

  private String boardAlreadyExists = "<red>A board with the name <white><name></white> already exists!</red> <white>Use <gray><hover:show_text:'<green>Click to run'><click:run_command:'/chess delete_board <name>'>/chess delete_board <name></gray> to delete it first if you want to replace it.";

  public Component boardAlreadyExists(final String name) {
    return parse(this.boardAlreadyExists, name(name));
  }

  private String boardCreated = "<green>Successfully created board</green><gray>:</gray> <name>";

  public Component boardCreated(final String name) {
    return parse(this.boardCreated, name(name));
  }

  private String boardDeleted = "<green>Successfully <red>deleted</red> board</green><gray>:</gray> <name>";

  public Component boardDeleted(final String name) {
    return parse(this.boardDeleted, name(name));
  }

  private static TagResolver name(final String name) {
    return unparsed("name", name);
  }

  private String noSuchBoard = "No board exists with the name '<name>'";

  public Component noSuchBoard(final String name) {
    return parse(this.noSuchBoard, name(name));
  }

  private String noMatchToCancel = "<red>No match to cancel at board '<name>'.";

  public Component noMatchToCancel(final String name) {
    return parse(this.noMatchToCancel, name(name));
  }

  private String boardOccupied = "<red>The <name> board is currently occupied!";

  public Component boardOccupied(final String name) {
    return parse(this.boardOccupied, name(name));
  }

  private String challengeSent = "<green>Challenge has been sent! </green><opponent_displayname><green> has 30 seconds to accept.";

  public Component challengeSent(final ChessPlayer player, final ChessPlayer opponent, final PieceColor playerColor) {
    return parse(this.challengeSent, playerOpponentTags(player, opponent, playerColor));
  }

  private String challengeReceived = "<green>You have been challenged to Chess by </green><challenger_displayname><green>! They chose to be <challenger_color><challenger_color_name></challenger_color>.\n" +
    "Time controls<gray>:</gray> <white><time_control></white>\n" +
    "Type <white><click:run_command:'/chess accept'><hover:show_text:'<green>Click to run'>/chess accept</white> to accept. Challenge expires in 30 seconds.";

  private String noTimeControls = "None";

  public Component challengeReceived(final ChessPlayer challenger, final ChessPlayer player, final PieceColor challengerColor, final @Nullable TimeControlSettings timeControl) {
    return parse(
      this.challengeReceived,
      challengerPlayerTags(challenger, player, challengerColor),
      timeControl != null ? unparsed("time_control", timeControl.toString()) : component("time_control", parse(this.noTimeControls))
    );
  }

  private String resumeChallengeReceived = "<green>You have been challenged to resume your match with </green><challenger_color>♚</challenger_color><challenger_displayname><green>!\n" +
    "Time controls<gray>:</gray> <white><time_control></white>\n" +
    "Type <white><click:run_command:'/chess accept'><hover:show_text:'<green>Click to run'>/chess accept</white> to accept. Challenge expires in 30 seconds.";

  public Component resumeChallengeReceived(final ChessPlayer challenger, final ChessPlayer player, final PieceColor challengerColor, final @Nullable TimeControlSettings timeControl) {
    return parse(
      this.resumeChallengeReceived,
      challengerPlayerTags(challenger, player, challengerColor),
      timeControl != null ? unparsed("time_control", timeControl.toString()) : component("time_control", parse(this.noTimeControls))
    );
  }

  private String idleTimeout = "<red>The match on <name> was cancelled because no move was made in time. The board has been reset.";

  public Component idleTimeout(final String name) {
    return parse(this.idleTimeout, name(name));
  }

  private String offlineTimeout = "<red>The match on <name> was cancelled because a player stayed offline too long. The board has been reset.";

  public Component offlineTimeout(final String name) {
    return parse(this.offlineTimeout, name(name));
  }

  private String playerWentOffline = "<yellow><player> left the match on <name>. The game will be cancelled if they stay offline too long.";

  public Component playerWentOffline(final String player, final String name) {
    return parse(this.playerWentOffline, unparsed("player", player), name(name));
  }

  private String idleTimeExtended = "<green>Your thinking time was extended.";

  public Component idleTimeExtended() {
    return parse(this.idleTimeExtended);
  }

  private String mustBeNearBoard = "<red>You must be near the chess board to extend your time.";

  public Component mustBeNearBoard() {
    return parse(this.mustBeNearBoard);
  }

  private String queuedForBoard = "<green>The <name> board is in use. You were added to the queue.";

  public Component queuedForBoard(final String name) {
    return parse(this.queuedForBoard, name(name));
  }

  private String queueTeleportWarning = "<yellow>The <name> board is ready. You will be teleported in <seconds> seconds. Use <white>/chess cancel_queue</white> to cancel.";

  public Component queueTeleportWarning(final String name, final int seconds) {
    return parse(this.queueTeleportWarning, name(name), parsed("seconds", String.valueOf(seconds)));
  }

  private String queueCancelled = "<red>You left the chess queue.";

  public Component queueCancelled() {
    return parse(this.queueCancelled);
  }

  private String queueSkipped = "<red>A queued match on <name> was skipped because a player was offline or cancelled.";

  public Component queueSkipped(final String name) {
    return parse(this.queueSkipped, name(name));
  }

  private String notInQueue = "<red>You are not waiting in a chess queue.";

  public Component notInQueue() {
    return parse(this.notInQueue);
  }

  private String challengeTimedOut = "<red>The chess challenge expired.";

  public Component challengeTimedOut() {
    return parse(this.challengeTimedOut);
  }

  private String challengeCancelled = "<red>The chess challenge was cancelled because a player left.";

  public Component challengeCancelled() {
    return parse(this.challengeCancelled);
  }

  private String noPendingChallenge = "<red>You do not have an incoming challenge!";

  public Component noPendingChallenge() {
    return parse(this.noPendingChallenge);
  }

  private String challengeDenied = "<opponent_displayname><red> denied your challenge.";

  public Component challengeDenied(final ChessPlayer player, final ChessPlayer opponent, final PieceColor playerColor) {
    return parse(this.challengeDenied, playerOpponentTags(player, opponent, playerColor));
  }

  private String challengeDeniedFeedback = "<green>Denied </green><challenger_displayname>'s <green>challenge.";

  public Component challengeDeniedFeedback(final ChessPlayer challenger, final ChessPlayer player, final PieceColor challengerColor) {
    return parse(this.challengeDeniedFeedback, challengerPlayerTags(challenger, player, challengerColor));
  }

  private String alreadyInGame = "<red>You are already in an active match.";

  public Component alreadyInGame() {
    return parse(this.alreadyInGame);
  }

  private String opponentAlreadyInGame = "<opponent_displayname><red> is already in an active match.";

  public Component opponentAlreadyInGame(final Player opponent) {
    return parse(
      this.opponentAlreadyInGame,
      component("opponent_name", opponent.name()),
      component("opponent_displayname", opponent.displayName())
    );
  }

  private String matchStarted = "<green>Match has started!";

  public Component matchStarted(final ChessBoard board, final ChessPlayer white, final ChessPlayer black) {
    return parse(this.matchStarted, blackWhitePlayerTags(black, white), unparsed("board", board.name()));
  }

  private String matchResumed = "<green>Match has resumed!";

  public Component matchResumed(final ChessBoard board, final ChessPlayer white, final ChessPlayer black) {
    return parse(this.matchResumed, blackWhitePlayerTags(black, white), unparsed("board", board.name()));
  }

  private String mustBeInMatch = "<red>You must be in a match to use this command.";

  public Component mustBeInMatch() {
    return parse(this.mustBeInMatch);
  }

  private String cpuEloOutOfRange = "<red><elo> is outside the strength this computer can play. Choose an Elo from <min> to <max>.";

  public Component cpuEloOutOfRange(final int elo, final int min, final int max) {
    return parse(
      this.cpuEloOutOfRange,
      unparsed("elo", Integer.toString(elo)),
      unparsed("min", Integer.toString(min)),
      unparsed("max", Integer.toString(max))
    );
  }

  private String nextPromotionSet = "<green>Your next pawn to reach the 1/8 rank will promote to <type>, instead of the default QUEEN.";

  public Component nextPromotionSet(final String type) {
    return parse(this.nextPromotionSet, unparsed("type", type));
  }

  private String cpuThinking = "<italic><cpu_color>♚</cpu_color><gray>CPU is thinking...";

  public Component cpuThinking(final PieceColor color) {
    return parse(this.cpuThinking, TagResolver.resolver("cpu_color", Tag.styling(color.textColor())));
  }

  private String madeMove = "<player_color>♚</player_color><player_displayname><gray>:</gray> <move>";

  public Component madeMove(final ChessPlayer mover, final ChessPlayer opponent, final PieceColor moverColor, final String move) {
    return parse(this.madeMove, playerOpponentTags(mover, opponent, moverColor), unparsed("move", move), unparsed("move_from", move.substring(0, 2)), unparsed("move_to", move.substring(2, 4)));
  }

  private String notInThisGame = "<red>You are not a player in this match.";

  public Component notInThisGame() {
    return parse(this.notInThisGame);
  }

  private String notYourMove = "<red>Not your move.";

  public Component notYourMove() {
    return parse(this.notYourMove);
  }

  private String chessEngineProcessing = "<red>Chess engine is currently processing, please try again shortly.";

  public Component chessEngineProcessing() {
    return parse(this.chessEngineProcessing);
  }

  private String notYourPiece = "<red>Not your piece.";

  public Component notYourPiece() {
    return parse(this.notYourPiece);
  }

  private String invalidMove = "<red>Invalid move.";

  public Component invalidMove() {
    return parse(this.invalidMove);
  }

  private String showingLegalMoves = "Highlighting of legal moves<gray>:</gray> <on_off>";

  public Component showingLegalMoves(final boolean value) {
    return parse(this.showingLegalMoves, this.onOff(value));
  }

  private String timeDisplay = "<opponent_color>♚</opponent_color><opponent_time> <gray>|</gray> <player_color>♚</player_color><player_time>";

  public Component timeDisplay(final ChessGame game, final PieceColor playerColor) {
    final ChessPlayer player = game.player(playerColor);
    final ChessPlayer opp = game.player(playerColor.other());
    return parse(
      this.timeDisplay,
      playerOpponentTags(player, opp, playerColor),
      unparsed("player_time", game.time(player).timeLeftString()),
      unparsed("opponent_time", game.time(opp).timeLeftString())
    );
  }

  private String invalidTimeControl = "Invalid time control '<input>', expected format is '<time>[:<increment>]'";

  public Component invalidTimeControl(final String input) {
    return parse(this.invalidTimeControl, unparsed("input", input));
  }

  private String ranOutOfTime = "<player_color>♚</player_color><player_displayname> ran out of time!";

  public Component ranOutOfTime(final ChessGame game, final PieceColor playerColor) {
    final ChessPlayer player = game.player(playerColor);
    final ChessPlayer opp = game.player(playerColor.other());
    return parse(this.ranOutOfTime, playerOpponentTags(player, opp, playerColor));
  }

  private String resetBoard = "<green>Successfully reset board '<name>'.";

  public Component resetBoard(final ChessBoard board) {
    return parse(this.resetBoard, name(board.name()));
  }

  private String matchCancelled = "<red>Match cancelled.";

  public Component matchCancelled() {
    return parse(this.matchCancelled);
  }

  private String pauseProposedSender = "<opponent_color>♚</opponent_color><opponent_displayname> has been notified that you wish to pause the match.";

  public Component pauseProposedSender(final ChessGame game, final PieceColor playerColor) {
    final ChessPlayer player = game.player(playerColor);
    final ChessPlayer opp = game.player(playerColor.other());
    return parse(this.pauseProposedSender, playerOpponentTags(player, opp, playerColor));
  }

  private String pauseProposedRecipient = "<hover:show_text:'Click to accept'><click:run_command:'/chess accept_pause'><opponent_color>♚</opponent_color><opponent_displayname> has proposed a pause on the match. Use <white>/chess accept_pause</white> to accept.";

  public Component pauseProposedRecipient(final ChessGame game, final PieceColor playerColor) {
    final ChessPlayer player = game.player(playerColor);
    final ChessPlayer opp = game.player(playerColor.other());
    return parse(this.pauseProposedRecipient, playerOpponentTags(player, opp, playerColor));
  }

  private String pausedMatch = "<green>Match has been paused. The board is free. Resume it from /chess, then Paused Matches.";

  public Component pausedMatch() {
    return parse(this.pausedMatch);
  }

  private String noPauseProposed = "<red>Your match does not have a pause proposed. Use /chess pause_match to propose one.";

  public Component noPauseProposed() {
    return parse(this.noPauseProposed);
  }

  private String opponentOffline = "<red><opponent_name> is not online!";

  public Component opponentOffline(final ChessPlayer opponent) {
    return parse(this.opponentOffline, component("opponent_displayname", opponent.displayName()), component("opponent_name", opponent.name()));
  }

  private String noSuchMatch = "<red>There is no match recorded with the id <match_id>.";

  public Component noSuchMatch(final UUID id) {
    return parse(this.noSuchMatch, parsed("match_id", id.toString()));
  }

  private String noPausedMatch = "<red>There is no paused match with the id <match_id>";

  public Component noPausedMatch(final UUID uuid) {
    return parse(this.noPausedMatch, parsed("match_id", uuid.toString()));
  }

  private String noPausedMatches = "<red>No paused matches found.";

  public Component noPausedMatches() {
    return parse(this.noPausedMatches);
  }

  private String noCompleteMatches = "<red>No complete matches found.";

  public Component noCompleteMatches() {
    return parse(this.noCompleteMatches);
  }

  private String youAreNotInThisMatch = "<red>You are not a player in that match.";

  public Component youAreNotInThisMatch() {
    return parse(this.youAreNotInThisMatch);
  }

  private String pausedMatchInfo = "<click:suggest_command:'/chess resume_match <match_id> '><white>♚</white><white_displayname> <i><gray>vs</i> <black>♚</black><black_displayname> <gray><i><time></gray> <export_button>";

  public Component pausedMatchInfo(final Database db, final GameState state, final boolean showExportButton) {
    return parse(
      this.pausedMatchInfo,
      blackWhitePlayerTags(state.blackOffline(db).join(), state.whiteOffline(db).join()),
      parsed("match_id", state.id().toString()),
      this.exportButton(showExportButton),
      this.timeTag(state)
    );
  }

  private String completeMatchInfo = "<white>♚</white><white_displayname> <i><gray>vs</i> <black>♚</black><black_displayname><gray>:</gray> <result><rating_change> <gray><i><time></gray> <export_button>";

  public Component completeMatchInfo(final Database db, final GameState state, final UUID perspective, final boolean showExportButton) {
    requireNonNull(state.result(), "result");
    final TagResolver ratingChange;
    if (state.result().noRatingChange()) {
      ratingChange = component("rating_change", empty());
    } else {
      final int eloChange = state.color(perspective) == PieceColor.WHITE ? state.result().whiteEloChange() : state.result().blackEloChange();
      ratingChange = component(
        "rating_change",
        textOfChildren(space(), this.plusMinus(eloChange), text(Math.abs(eloChange)))
      );
    }
    return parse(
      this.completeMatchInfo,
      blackWhitePlayerTags(state.blackOffline(db).join(), state.whiteOffline(db).join()),
      component("result", state.result().describe(this)),
      parsed("match_id", state.id().toString()),
      ratingChange,
      this.exportButton(showExportButton),
      this.timeTag(state)
    );
  }

  private String exportButton = "<hover:show_text:'Click to export match in PGN format'><click:run_command:'/chess export_match <match_id>'><green>↓";

  private TagResolver exportButton(final boolean allow) {
    return TagResolver.resolver("export_button", (queue, context) -> {
      if (allow) {
        return Tag.selfClosingInserting(context.deserialize(this.exportButton));
      }
      return Tag.selfClosingInserting(Component.empty());
    });
  }

  private String cannotExportIncomplete = "<red>You do not have permission to export incomplete matches.";

  public Component cannotExportIncomplete() {
    return parse(this.cannotExportIncomplete);
  }

  private String cannotExportOthers = "<red>You do not have permission to export matches that you are not a participant in.";

  public Component cannotExportOthers() {
    return parse(this.cannotExportOthers);
  }

  private String clickToCopyPgn = "<green>Click to copy exported PGN.";

  public Component clickToCopyPgn() {
    return parse(this.clickToCopyPgn);
  }

  private String leaderboardHeader = "<green><bold>ChesCraft server leaderboard";

  public Component leaderboardHeader() {
    return parse(this.leaderboardHeader);
  }

  private TagResolver timeTag(final GameState state) {
    final Timestamp timestamp = requireNonNull(state.lastUpdated(), "lastUpdated");
    final LocalDateTime localDateTime = timestamp.toLocalDateTime();
    final int hour = localDateTime.getHour();

    return component(
      "time",
      this.timestamp(
        localDateTime.getYear(),
        localDateTime.getMonthValue(),
        localDateTime.getDayOfMonth(),
        hour > 12 ? hour - 12 : hour,
        hour,
        localDateTime.getMinute(),
        hour <= 11
      )
    );
  }

  private String pausedMatchesHeader = "<green><bold>Paused matches for <displayname>";

  public Component pausedMatchesHeader(final Component username, final Component displayName) {
    return parse(this.pausedMatchesHeader, component("username", username), component("displayname", displayName));
  }

  private String matchHistoryHeader = "<green><bold>Match history</green> <displayname> <gray>(<white><rating></white>)";

  public Component matchHistoryHeader(final Component username, final Component displayName, final int rating) {
    return parse(this.matchHistoryHeader, component("username", username), component("displayname", displayName), parsed("rating", String.valueOf(rating)));
  }

  private String clickForPreviousPage = "Click for previous page";

  public Component clickForPreviousPage() {
    return parse(this.clickForPreviousPage);
  }

  private String clickForNextPage = "Click for next page";

  public Component clickForNextPage() {
    return parse(this.clickForNextPage);
  }

  private String pageOutOfRange = "<red>Page <page> is out of range! There are only <pages> pages.";

  public Component pageOutOfRange(final int page, final int pages) {
    return parse(this.pageOutOfRange, parsed("page", String.valueOf(page)), parsed("pages", String.valueOf(pages)));
  }

  private String paginationFooter = "<gray>Page <page><white>/</white><pages> <aqua><buttons>";

  public Component paginationFooter(final int page, final int pages, final ComponentLike buttons) {
    return parse(
      this.paginationFooter,
      parsed("page", String.valueOf(page)),
      parsed("pages", String.valueOf(pages)),
      component("buttons", buttons)
    );
  }

  private String nonPlayerMustProvidePlayer = "<red>Must specify the player.";

  public Component nonPlayerMustProvidePlayer() {
    return parse(this.nonPlayerMustProvidePlayer);
  }

  private String timestamp = "<month>/<day>/<year_short> <hour>:<minute><am:AM:PM>";

  public Component timestamp(
    final int year,
    final int month,
    final int day,
    final int hour,
    final int hour24,
    final int minute,
    final boolean am
  ) {
    return parse(
      this.timestamp,
      parsed("year", String.valueOf(year)),
      parsed("year_short", String.valueOf(year).substring(2)),
      parsed("month", String.valueOf(month)),
      parsed("day", String.valueOf(day)),
      parsed("hour", String.valueOf(hour)),
      parsed("hour_military", String.valueOf(hour24)),
      parsed("minute", String.format("%02d", minute)),
      new OptionTagResolver("am", am)
    );
  }

  private String resultWin = "<winner_color>♚</winner_color>Checkmate";

  public Component resultWin(final PieceColor winner) {
    return parse(this.resultWin, Placeholder.styling("winner_color", winner.textColor()), Placeholder.styling("loser_color", winner.other().textColor()));
  }

  private String resultOutOfTime = "<loser_color>♚</loser_color>Out of time";

  public Component resultOutOfTime(final PieceColor loser) {
    return parse(this.resultOutOfTime, Placeholder.styling("winner_color", loser.other().textColor()), Placeholder.styling("loser_color", loser.textColor()));
  }

  private String resultStalemate = "Stalemate";

  public Component resultStalemate() {
    return parse(this.resultStalemate);
  }

  private String resultDrawByRepetition = "Draw by repetition";

  public Component resultDrawByRepetition() {
    return parse(this.resultDrawByRepetition);
  }

  private String resultDrawByFiftyMoveRule = "Draw by 50 move rule";

  public Component resultDrawByFiftyMoveRule() {
    return parse(this.resultDrawByFiftyMoveRule);
  }

  private String resultForfeit = "<forfeit_color>♚</forfeit_color>Forfeit";

  public Component resultForfeit(final PieceColor forfeited) {
    return parse(this.resultForfeit, Placeholder.styling("forfeit_color", forfeited.textColor()), Placeholder.styling("winner_color", forfeited.other().textColor()));
  }

  private final transient Component plus = text('+', GREEN);
  private final transient Component minus = text('-', RED);

  private Component plusMinus(final int num) {
    return num > 0 ? this.plus : this.minus;
  }

  private String on = "<green>On";

  public Component on() {
    return parse(this.on);
  }

  private String off = "<red>Off";

  public Component off() {
    return parse(this.off);
  }

  private TagResolver onOff(final boolean value) {
    if (value) {
      return component("on_off", this.on());
    }
    return component("on_off", this.off());
  }

  private transient boolean dutch;

  public static Messages dutch() {
    final Messages messages = new Messages();
    messages.dutch = true;
    messages.checkmate = "<winner_color>♚</winner_color><winner_displayname> <green>heeft <loser_color>♚</loser_color></green><loser_displayname><green> schaakmat gezet!";
    messages.stalemate = "<black>♚</black><black_displayname> <green>speelde pat tegen <white>♚</white></green><white_displayname><green>!";
    messages.drawByRepetition = "<black>♚</black><black_displayname> <green>speelde remise door zetherhaling tegen <white>♚</white></green><white_displayname><green>!";
    messages.drawByFiftyMoveRule = "<black>♚</black><black_displayname> <green>speelde remise door de vijftigzettenregel tegen <white>♚</white></green><white_displayname><green>!";
    messages.forfeit = "<loser_color>♚</loser_color><loser_displayname> <green>heeft opgegeven tegen <winner_color>♚</winner_color></green><winner_displayname><green>!";
    messages.boardAlreadyExists = "<red>Er bestaat al een bord met de naam <white><name></white>!</red> <white>Gebruik <gray><hover:show_text:'<green>Klik om uit te voeren'><click:run_command:'/chess delete_board <name>'>/chess delete_board <name></gray> om het eerst te verwijderen als je het wilt vervangen.";
    messages.boardCreated = "<green>Bord aangemaakt</green><gray>:</gray> <name>";
    messages.boardDeleted = "<green>Bord <red>verwijderd</red></green><gray>:</gray> <name>";
    messages.noSuchBoard = "Er bestaat geen bord met de naam '<name>'";
    messages.noMatchToCancel = "<red>Er is geen partij om te annuleren op bord '<name>'.";
    messages.boardOccupied = "<red>Bord <name> is bezet!";
    messages.challengeSent = "<green>Uitdaging verstuurd! </green><opponent_displayname><green> heeft 30 seconden om te accepteren.";
    messages.challengeReceived = "<green>Je bent uitgedaagd voor een schaakpartij door </green><challenger_displayname><green>! De uitdager speelt met <challenger_color><challenger_color_name></challenger_color>.\n" +
      "Speeltempo<gray>:</gray> <white><time_control></white>\n" +
      "Typ <white><click:run_command:'/chess accept'><hover:show_text:'<green>Klik om uit te voeren'>/chess accept</white> om te accepteren. De uitdaging verloopt over 30 seconden.";
    messages.noTimeControls = "Geen";
    messages.resumeChallengeReceived = "<green>Je bent uitgedaagd om je partij te hervatten tegen </green><challenger_color>♚</challenger_color><challenger_displayname><green>!\n" +
      "Speeltempo<gray>:</gray> <white><time_control></white>\n" +
      "Typ <white><click:run_command:'/chess accept'><hover:show_text:'<green>Klik om uit te voeren'>/chess accept</white> om te accepteren. De uitdaging verloopt over 30 seconden.";
    messages.idleTimeout = "<red>De partij op <name> is gestopt omdat er te lang geen zet is gedaan. Het bord is gereset.";
    messages.offlineTimeout = "<red>De partij op <name> is gestopt omdat een speler te lang offline bleef. Het bord is gereset.";
    messages.playerWentOffline = "<yellow><player> heeft de partij op <name> verlaten. De partij stopt als die speler te lang offline blijft.";
    messages.idleTimeExtended = "<green>Je bedenktijd is verlengd.";
    messages.mustBeNearBoard = "<red>Je moet bij het schaakbord staan om je tijd te verlengen.";
    messages.queuedForBoard = "<green>Bord <name> is bezet. Je staat nu in de wachtrij.";
    messages.queueTeleportWarning = "<yellow>Bord <name> is vrij. Je wordt over <seconds> seconden geteleporteerd. Gebruik <white>/chess cancel_queue</white> om te annuleren.";
    messages.queueCancelled = "<red>Je hebt de schaakwachtrij verlaten.";
    messages.queueSkipped = "<red>Een wachtende partij op <name> is overgeslagen omdat een speler offline was of annuleerde.";
    messages.notInQueue = "<red>Je staat niet in een schaakwachtrij.";
    messages.challengeTimedOut = "<red>De schaakuitdaging is verlopen.";
    messages.challengeCancelled = "<red>De schaakuitdaging is geannuleerd omdat een speler wegging.";
    messages.noPendingChallenge = "<red>Je hebt geen binnenkomende uitdaging!";
    messages.challengeDenied = "<opponent_displayname><red> heeft je uitdaging geweigerd.";
    messages.challengeDeniedFeedback = "<green>Je hebt de uitdaging van </green><challenger_displayname><green> geweigerd.";
    messages.alreadyInGame = "<red>Je zit al in een partij.";
    messages.opponentAlreadyInGame = "<opponent_displayname><red> zit al in een partij.";
    messages.matchStarted = "<green>De partij is begonnen!";
    messages.matchResumed = "<green>De partij is hervat!";
    messages.mustBeInMatch = "<red>Je moet in een partij zitten om dit commando te gebruiken.";
    messages.cpuEloOutOfRange = "<red><elo> valt buiten de sterkte die deze computer kan spelen. Kies een Elo van <min> tot <max>.";
    messages.nextPromotionSet = "<green>Je volgende pion die promoveert, wordt een <type> in plaats van de standaard dame.";
    messages.cpuThinking = "<italic><cpu_color>♚</cpu_color><gray>De computer denkt na...";
    messages.notInThisGame = "<red>Je speelt niet mee in deze partij.";
    messages.notYourMove = "<red>Je bent niet aan zet.";
    messages.chessEngineProcessing = "<red>De schaakengine is nog bezig, probeer het zo opnieuw.";
    messages.notYourPiece = "<red>Dat is niet jouw stuk.";
    messages.invalidMove = "<red>Ongeldige zet.";
    messages.showingLegalMoves = "Geldige zetten markeren<gray>:</gray> <on_off>";
    messages.invalidTimeControl = "Ongeldig speeltempo '<input>', verwacht formaat is '<time>[:<increment>]'";
    messages.ranOutOfTime = "<player_color>♚</player_color><player_displayname> heeft geen tijd meer!";
    messages.resetBoard = "<green>Bord '<name>' is gereset.";
    messages.matchCancelled = "<red>Partij geannuleerd.";
    messages.pauseProposedSender = "<opponent_color>♚</opponent_color><opponent_displayname> weet nu dat je de partij wilt pauzeren.";
    messages.pausedMatchInfo = "<click:suggest_command:'/chess resume_match <match_id> '><white>♚</white><white_displayname> <i><gray>tegen</i> <black>♚</black><black_displayname> <gray><i><time></gray> <export_button>";
    messages.completeMatchInfo = "<white>♚</white><white_displayname> <i><gray>tegen</i> <black>♚</black><black_displayname><gray>:</gray> <result><rating_change> <gray><i><time></gray> <export_button>";
    messages.paginationFooter = "<gray>Pagina <page><white>/</white><pages> <aqua><buttons>";
    messages.pauseProposedRecipient = "<hover:show_text:'Klik om te accepteren'><click:run_command:'/chess accept_pause'><opponent_color>♚</opponent_color><opponent_displayname> wil de partij pauzeren. Gebruik <white>/chess accept_pause</white> om te accepteren.";
    messages.pausedMatch = "<green>De partij is gepauzeerd. Het bord is vrij. Hervat de partij via /chess en daarna Gepauzeerde partijen.";
    messages.noPauseProposed = "<red>Er is geen pauze voorgesteld. Gebruik /chess pause_match om er een voor te stellen.";
    messages.opponentOffline = "<red><opponent_name> is niet online!";
    messages.noSuchMatch = "<red>Er is geen partij opgeslagen met id <match_id>.";
    messages.noPausedMatch = "<red>Er is geen gepauzeerde partij met id <match_id>";
    messages.noPausedMatches = "<red>Geen gepauzeerde partijen gevonden.";
    messages.noCompleteMatches = "<red>Geen afgelopen partijen gevonden.";
    messages.youAreNotInThisMatch = "<red>Je speelde niet mee in die partij.";
    messages.exportButton = "<hover:show_text:'Klik om de partij als PGN te exporteren'><click:run_command:'/chess export_match <match_id>'><green>↓";
    messages.cannotExportIncomplete = "<red>Je mag geen onafgemaakte partijen exporteren.";
    messages.cannotExportOthers = "<red>Je mag geen partijen exporteren waar je niet aan meedeed.";
    messages.clickToCopyPgn = "<green>Klik om de geëxporteerde PGN te kopiëren.";
    messages.leaderboardHeader = "<green><bold>ChessCraft-ranglijst van deze server";
    messages.pausedMatchesHeader = "<green><bold>Gepauzeerde partijen van <displayname>";
    messages.matchHistoryHeader = "<green><bold>Partijgeschiedenis</green> <displayname> <gray>(<white><rating></white>)";
    messages.clickForPreviousPage = "Klik voor de vorige pagina";
    messages.clickForNextPage = "Klik voor de volgende pagina";
    messages.pageOutOfRange = "<red>Pagina <page> bestaat niet! Er zijn maar <pages> pagina's.";
    messages.nonPlayerMustProvidePlayer = "<red>Geef de speler op.";
    messages.timestamp = "<day>-<month>-<year> <hour_military>:<minute>";
    messages.resultWin = "<winner_color>♚</winner_color>Schaakmat";
    messages.resultOutOfTime = "<loser_color>♚</loser_color>Tijd om";
    messages.resultStalemate = "Pat";
    messages.resultDrawByRepetition = "Remise door zetherhaling";
    messages.resultDrawByFiftyMoveRule = "Remise door de vijftigzettenregel";
    messages.resultForfeit = "<forfeit_color>♚</forfeit_color>Opgegeven";
    messages.on = "<green>Aan";
    messages.off = "<red>Uit";
    return messages;
  }

  public String pieceName(final PieceType type) {
    if (!this.dutch) {
      return type.toString();
    }
    return switch (type) {
      case QUEEN -> "dame";
      case ROOK -> "toren";
      case KNIGHT -> "paard";
      case BISHOP -> "loper";
      case PAWN -> "pion";
      case KING -> "koning";
    };
  }

  public String lookedPiece(final Piece piece) {
    final String color = this.dutch
      ? (piece.color() == PieceColor.WHITE ? "wit" : "zwart")
      : (piece.color() == PieceColor.WHITE ? "white" : "black");
    final String name = this.dutch
      ? this.pieceName(piece.type())
      : piece.type().name().toLowerCase(Locale.ROOT);
    return color + " " + name;
  }

  public String hologramHeadline(final String key, final String winner, final String loser) {
    if (!this.dutch) {
      return switch (key) {
        case "checkmate" -> winner + " beat " + loser + " by checkmate";
        case "stalemate" -> "Draw by stalemate";
        case "repetition" -> "Draw by repetition";
        case "fifty" -> "Draw by the fifty-move rule";
        case "forfeit" -> loser + " forfeited. " + winner + " wins";
        case "timeout" -> loser + " ran out of time. " + winner + " wins";
        case "cancelled" -> "Match cancelled";
        case "idle" -> "Match cancelled: idle timeout";
        case "offline" -> "Match cancelled: a player stayed offline";
        case "paused" -> "Match paused";
        default -> "Match ended";
      };
    }
    return switch (key) {
      case "checkmate" -> winner + " heeft " + loser + " schaakmat gezet";
      case "stalemate" -> "Remise door pat";
      case "repetition" -> "Remise door zetherhaling";
      case "fifty" -> "Remise door de vijftigzettenregel";
      case "forfeit" -> loser + " heeft opgegeven. " + winner + " wint";
      case "timeout" -> "De tijd van " + loser + " is om. " + winner + " wint";
      case "cancelled" -> "Partij geannuleerd";
      case "idle" -> "Partij gestopt: te lang geen zet";
      case "offline" -> "Partij gestopt: een speler bleef te lang offline";
      case "paused" -> "Partij gepauzeerd";
      default -> "Partij afgelopen";
    };
  }

  private TagResolver playerOpponentTags(final ChessPlayer player, final ChessPlayer opponent, final PieceColor playerColor) {
    return this.localizedPlayerTags(player, "player", opponent, "opponent", playerColor);
  }

  private TagResolver challengerPlayerTags(final ChessPlayer challenger, final ChessPlayer player, final PieceColor challengerColor) {
    return this.localizedPlayerTags(challenger, "challenger", player, "player", challengerColor);
  }

  private TagResolver blackWhitePlayerTags(final ChessPlayer black, final ChessPlayer white) {
    return this.localizedPlayerTags(black, "black", white, "white", PieceColor.BLACK);
  }

  private TagResolver winLoseTags(final ChessPlayer win, final ChessPlayer lose, final PieceColor winColor) {
    return this.localizedPlayerTags(win, "winner", lose, "loser", winColor);
  }

  private TagResolver localizedPlayerTags(
    final ChessPlayer p1,
    final String p1prefix,
    final ChessPlayer p2,
    final String p2prefix,
    final PieceColor p1Color
  ) {
    return TagResolver.resolver(
      this.coloredPlayerTags(p1, p1prefix, p1Color),
      this.coloredPlayerTags(p2, p2prefix, p1Color.other())
    );
  }

  private TagResolver coloredPlayerTags(final ChessPlayer player, final String prefix, final PieceColor color) {
    return TagResolver.resolver(
      TagResolver.resolver(prefix + "_color", Tag.styling(color.textColor())),
      unparsed(prefix + "_color_name", this.dutch ? (color == PieceColor.WHITE ? "wit" : "zwart") : color.toString()),
      component(prefix + "_name", player.name()),
      component(prefix + "_displayname", player.displayName())
    );
  }

  public static TagResolver playerTags(
    final ChessPlayer p1,
    final String p1prefix,
    final ChessPlayer p2,
    final String p2prefix,
    final PieceColor p1Color
  ) {
    return TagResolver.resolver(
      playerTags(p1, p1prefix, p1Color),
      playerTags(p2, p2prefix, p1Color.other())
    );
  }

  public static TagResolver playerTags(
    final ChessPlayer player,
    final String prefix,
    final PieceColor color
  ) {
    return TagResolver.resolver(
      TagResolver.resolver(prefix + "_color", Tag.styling(color.textColor())),
      unparsed(prefix + "_color_name", color.toString()),
      component(prefix + "_name", player.name()),
      component(prefix + "_displayname", player.displayName())
    );
  }

  private static Component parse(final String input, final TagResolver... tagResolvers) {
    return MiniMessage.miniMessage().deserialize(input, tagResolvers);
  }
}
