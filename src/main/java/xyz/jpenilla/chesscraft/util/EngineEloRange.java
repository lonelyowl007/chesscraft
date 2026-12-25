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
package xyz.jpenilla.chesscraft.util;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;

public final class EngineEloRange {
  private static final Pattern UCI_ELO = Pattern.compile(
    "option name UCI_Elo type spin default \\d+ min (\\d+) max (\\d+)"
  );
  private static final int[] PRESETS = {1400, 1600, 1800, 2000, 2200, 2400};

  private final int min;
  private final int max;

  public EngineEloRange(final int min, final int max) {
    this.min = min;
    this.max = max;
  }

  public int min() {
    return this.min;
  }

  public int max() {
    return this.max;
  }

  public boolean contains(final int elo) {
    return elo >= this.min && elo <= this.max;
  }

  public int[] choices() {
    final List<Integer> choices = new ArrayList<>();
    choices.add(this.min);
    for (final int preset : PRESETS) {
      if (preset > this.min && preset <= this.max) {
        choices.add(preset);
      }
    }
    return choices.stream().mapToInt(Integer::intValue).toArray();
  }

  public List<String> choiceSuggestions() {
    final List<String> suggestions = new ArrayList<>();
    for (final int elo : this.choices()) {
      suggestions.add(Integer.toString(elo));
    }
    return suggestions;
  }

  public static EngineEloRange detect(final Path engine, final String configValue, final Logger logger) {
    final @Nullable EngineEloRange probed = probe(engine, logger);
    if (probed != null) {
      logger.info("Chess engine Elo range is " + probed.min + " to " + probed.max + ".");
      return probed;
    }
    final EngineEloRange fallback = fallback(configValue);
    logger.warning(
      "Could not read the chess engine Elo range. Using " + fallback.min + " to " + fallback.max + " for '" + configValue + "'."
    );
    return fallback;
  }

  static EngineEloRange fallback(final String configValue) {
    if (configValue.contains(":")) {
      final String version = configValue.split(":", 2)[0];
      final String[] parts = version.split("\\.");
      try {
        final int major = Integer.parseInt(parts[0]);
        if (major >= 16) {
          return new EngineEloRange(1320, 3190);
        }
        if (major == 14 || major == 15) {
          return new EngineEloRange(1350, 2850);
        }
      } catch (final NumberFormatException ignored) {
        // Use the narrower shared range below.
      }
    }
    return new EngineEloRange(1350, 2850);
  }

  private static @Nullable EngineEloRange probe(final Path engine, final Logger logger) {
    Process process = null;
    try {
      process = new ProcessBuilder(engine.toAbsolutePath().toString()).start();
      try (
        BufferedWriter input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))
      ) {
        input.write("uci\n");
        input.flush();
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        @Nullable Integer min = null;
        @Nullable Integer max = null;
        String line;
        while (System.nanoTime() < deadline && (line = output.readLine()) != null) {
          final Matcher matcher = UCI_ELO.matcher(line.trim());
          if (matcher.matches()) {
            min = Integer.parseInt(matcher.group(1));
            max = Integer.parseInt(matcher.group(2));
          }
          if (line.trim().equals("uciok")) {
            break;
          }
        }
        input.write("quit\n");
        input.flush();
        if (min != null && max != null && min <= max) {
          return new EngineEloRange(min, max);
        }
      }
    } catch (final Exception ex) {
      logger.log(Level.WARNING, "Failed to query the chess engine Elo range", ex);
    } finally {
      if (process != null) {
        process.destroy();
        try {
          if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroyForcibly();
          }
        } catch (final InterruptedException ex) {
          Thread.currentThread().interrupt();
          process.destroyForcibly();
        }
      }
    }
    return null;
  }
}
