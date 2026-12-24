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
package xyz.jpenilla.chesscraft.command;

import java.util.Map;
import org.bukkit.command.CommandSender;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.incendo.cloud.caption.Caption;
import org.incendo.cloud.caption.CaptionProvider;
import xyz.jpenilla.chesscraft.ChessCraft;

final class CommandCaptions implements CaptionProvider<CommandSender> {
  private static final Map<String, String> ENGLISH = Map.ofEntries(
    Map.entry("argument.parse.failure.boolean", "Could not parse boolean from '<input>'"),
    Map.entry("argument.parse.failure.number", "'<input>' is not a valid number in the range <min> to <max>"),
    Map.entry("argument.parse.failure.char", "'<input>' is not a valid character"),
    Map.entry("argument.parse.failure.string", "'<input>' is not a valid string of type <stringMode>"),
    Map.entry("argument.parse.failure.uuid", "'<input>' is not a valid UUID"),
    Map.entry("argument.parse.failure.enum", "'<input>' is not one of the following: <acceptableValues>"),
    Map.entry("argument.parse.failure.regex", "'<input>' does not match '<pattern>'"),
    Map.entry("argument.parse.failure.flag.unknown", "Unknown flag '<flag>'"),
    Map.entry("argument.parse.failure.flag.duplicate_flag", "Duplicate flag '<flag>'"),
    Map.entry("argument.parse.failure.flag.no_flag_started", "No flag started. Don't know what to do with '<input>'"),
    Map.entry("argument.parse.failure.flag.missing_argument", "Missing argument for '<flag>'"),
    Map.entry("argument.parse.failure.flag.no_permission", "You don't have permission to use '<flag>'"),
    Map.entry("argument.parse.failure.color", "'<input>' is not a valid color"),
    Map.entry("argument.parse.failure.duration", "'<input>' is not a duration format"),
    Map.entry("argument.parse.failure.aggregate.missing", "Missing component '<component>'"),
    Map.entry("argument.parse.failure.aggregate.failure", "Invalid component '<component>': <failure>"),
    Map.entry("argument.parse.failure.either", "Could not resolve <primary> or <fallback> from '<input>'"),
    Map.entry("exception.unexpected", "An internal error occurred while attempting to perform this command."),
    Map.entry("exception.invalid_argument", "Invalid command argument: <cause>."),
    Map.entry("exception.no_such_command", "Unknown command."),
    Map.entry("exception.no_permission", "I'm sorry, but you do not have permission to perform this command."),
    Map.entry("exception.invalid_sender", "<actual> is not allowed to execute that command. Must be of type <expected>."),
    Map.entry("exception.invalid_sender_list", "<actual> is not allowed to execute that command. Must be one of <expected>."),
    Map.entry("exception.invalid_syntax", "Invalid command syntax. Correct command syntax is: <syntax>."),
    Map.entry("argument.parse.failure.enchantment", "'<input>' is not a valid enchantment"),
    Map.entry("argument.parse.failure.material", "'<input>' is not a valid material name"),
    Map.entry("argument.parse.failure.offlineplayer", "No player found for input '<input>'"),
    Map.entry("argument.parse.failure.player", "No player found for input '<input>'"),
    Map.entry("argument.parse.failure.world", "'<input>' is not a valid Minecraft world"),
    Map.entry("argument.parse.failure.selector.unsupported", "Entity selector argument type not supported below Minecraft 1.13."),
    Map.entry("argument.parse.failure.location.invalid_format", "'<input>' is not a valid location. Required format is '<x> <y> <z>'"),
    Map.entry("argument.parse.failure.location.mixed_local_absolute", "Cannot mix local and absolute coordinates. (either all coordinates use '^' or none do)"),
    Map.entry("argument.parse.failure.namespacedkey.namespace", "Invalid namespace '<input>'. Must be [a-z0-9._-]"),
    Map.entry("argument.parse.failure.namespacedkey.key", "Invalid key '<input>'. Must be [a-z0-9/._-]"),
    Map.entry("argument.parse.failure.namespacedkey.need_namespace", "Invalid input '<input>', requires an explicit namespace."),
    Map.entry("argument.parse.failure.registry_entry.missing", "No such entry '<input>' in '<registry>' registry."),
    Map.entry("help.minecraft.help", "Help"),
    Map.entry("help.minecraft.command", "Command"),
    Map.entry("help.minecraft.description", "Description"),
    Map.entry("help.minecraft.no_description", "No description"),
    Map.entry("help.minecraft.arguments", "Arguments"),
    Map.entry("help.minecraft.optional", "Optional"),
    Map.entry("help.minecraft.showing_results_for_query", "Showing search results for query"),
    Map.entry("help.minecraft.no_results_for_query", "No results for query"),
    Map.entry("help.minecraft.available_commands", "Available Commands"),
    Map.entry("help.minecraft.click_to_show_help", "Click to show help for this command"),
    Map.entry("help.minecraft.page_out_of_range", "Error: Page <page> is not in range. Must be in range [1, <max_pages>]"),
    Map.entry("help.minecraft.click_for_next_page", "Click for next page"),
    Map.entry("help.minecraft.click_for_previous_page", "Click for previous page")
  );

  private static final Map<String, String> DUTCH = Map.ofEntries(
    Map.entry("argument.parse.failure.boolean", "Kon geen ja of nee lezen uit '<input>'"),
    Map.entry("argument.parse.failure.number", "'<input>' is geen geldig getal tussen <min> en <max>"),
    Map.entry("argument.parse.failure.char", "'<input>' is geen geldig teken"),
    Map.entry("argument.parse.failure.string", "'<input>' is geen geldige tekst van het type <stringMode>"),
    Map.entry("argument.parse.failure.uuid", "'<input>' is geen geldige UUID"),
    Map.entry("argument.parse.failure.enum", "'<input>' is geen van deze waarden: <acceptableValues>"),
    Map.entry("argument.parse.failure.regex", "'<input>' komt niet overeen met '<pattern>'"),
    Map.entry("argument.parse.failure.flag.unknown", "Onbekende vlag '<flag>'"),
    Map.entry("argument.parse.failure.flag.duplicate_flag", "Vlag '<flag>' staat er dubbel in"),
    Map.entry("argument.parse.failure.flag.no_flag_started", "Er is geen vlag begonnen. '<input>' hoort hier niet"),
    Map.entry("argument.parse.failure.flag.missing_argument", "Er ontbreekt een waarde voor '<flag>'"),
    Map.entry("argument.parse.failure.flag.no_permission", "Je mag de vlag '<flag>' niet gebruiken"),
    Map.entry("argument.parse.failure.color", "'<input>' is geen geldige kleur"),
    Map.entry("argument.parse.failure.duration", "'<input>' is geen geldige tijdsduur"),
    Map.entry("argument.parse.failure.aggregate.missing", "Onderdeel '<component>' ontbreekt"),
    Map.entry("argument.parse.failure.aggregate.failure", "Ongeldig onderdeel '<component>': <failure>"),
    Map.entry("argument.parse.failure.either", "Kon <primary> of <fallback> niet lezen uit '<input>'"),
    Map.entry("exception.unexpected", "Er ging iets mis bij het uitvoeren van dit commando."),
    Map.entry("exception.invalid_argument", "Ongeldig commandargument: <cause>."),
    Map.entry("exception.no_such_command", "Onbekend commando."),
    Map.entry("exception.no_permission", "Je hebt geen toestemming om dit commando te gebruiken."),
    Map.entry("exception.invalid_sender", "<actual> mag dit commando niet uitvoeren. Dit moet een <expected> zijn."),
    Map.entry("exception.invalid_sender_list", "<actual> mag dit commando niet uitvoeren. Dit moet een van deze zijn: <expected>."),
    Map.entry("exception.invalid_syntax", "Ongeldige commandosyntaxis. De juiste syntaxis is: <syntax>."),
    Map.entry("argument.parse.failure.enchantment", "'<input>' is geen geldige betovering"),
    Map.entry("argument.parse.failure.material", "'<input>' is geen geldige materiaalnaam"),
    Map.entry("argument.parse.failure.offlineplayer", "Geen speler gevonden voor '<input>'"),
    Map.entry("argument.parse.failure.player", "Geen speler gevonden voor '<input>'"),
    Map.entry("argument.parse.failure.world", "'<input>' is geen geldige Minecraft-wereld"),
    Map.entry("argument.parse.failure.selector.unsupported", "Entity selectors werken niet onder Minecraft 1.13."),
    Map.entry("argument.parse.failure.location.invalid_format", "'<input>' is geen geldige locatie. Gebruik '<x> <y> <z>'"),
    Map.entry("argument.parse.failure.location.mixed_local_absolute", "Je kunt lokale en absolute coördinaten niet mengen. Gebruik overal '^' of nergens."),
    Map.entry("argument.parse.failure.namespacedkey.namespace", "Ongeldige namespace '<input>'. Gebruik [a-z0-9._-]"),
    Map.entry("argument.parse.failure.namespacedkey.key", "Ongeldige sleutel '<input>'. Gebruik [a-z0-9/._-]"),
    Map.entry("argument.parse.failure.namespacedkey.need_namespace", "Ongeldige invoer '<input>'. Er is een namespace nodig."),
    Map.entry("argument.parse.failure.registry_entry.missing", "Geen item '<input>' in register '<registry>'."),
    Map.entry("help.minecraft.help", "Help"),
    Map.entry("help.minecraft.command", "Commando"),
    Map.entry("help.minecraft.description", "Beschrijving"),
    Map.entry("help.minecraft.no_description", "Geen beschrijving"),
    Map.entry("help.minecraft.arguments", "Argumenten"),
    Map.entry("help.minecraft.optional", "Optioneel"),
    Map.entry("help.minecraft.showing_results_for_query", "Zoekresultaten voor"),
    Map.entry("help.minecraft.no_results_for_query", "Geen resultaten voor"),
    Map.entry("help.minecraft.available_commands", "Beschikbare commando's"),
    Map.entry("help.minecraft.click_to_show_help", "Klik voor hulp bij dit commando"),
    Map.entry("help.minecraft.page_out_of_range", "Pagina <page> bestaat niet. Kies een pagina van 1 tot <max_pages>."),
    Map.entry("help.minecraft.click_for_next_page", "Klik voor de volgende pagina"),
    Map.entry("help.minecraft.click_for_previous_page", "Klik voor de vorige pagina")
  );

  private final ChessCraft plugin;

  CommandCaptions(final ChessCraft plugin) {
    this.plugin = plugin;
  }

  @Override
  public @Nullable String provide(final Caption caption, final CommandSender sender) {
    final Map<String, String> captions = this.plugin.dutch() ? DUTCH : ENGLISH;
    return captions.get(caption.key());
  }
}
