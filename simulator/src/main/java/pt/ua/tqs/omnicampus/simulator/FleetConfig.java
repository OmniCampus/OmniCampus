package pt.ua.tqs.omnicampus.simulator;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The simulated fleet: the terminals and how many bikes there are. Bike ids are the frame numbers the platform
 * registered (BR-27), built from the prefix and a 4-digit sequence: {@code UVS-0001}, {@code UVS-0002}, ...
 */
public record FleetConfig(String bikePrefix, int bikes, List<TerminalSpec> terminals) {

    static final String DEFAULT_FLEET = "/fleet.json";
    // A number missing from the file is an error: read as zero, it would put a terminal in the Gulf of Guinea.
    private static final JsonMapper MAPPER = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .build();

    public FleetConfig {
        if (bikePrefix == null || bikePrefix.isBlank()) {
            throw new IllegalArgumentException("bikePrefix is required");
        }
        if (bikes < 0) {
            throw new IllegalArgumentException("bikes cannot be negative");
        }
        if (terminals == null || terminals.isEmpty()) {
            throw new IllegalArgumentException("the fleet needs at least one terminal");
        }
        terminals = List.copyOf(terminals);
        var ids = new HashSet<String>();
        for (TerminalSpec terminal : terminals) {
            if (!ids.add(terminal.id())) {
                throw new IllegalArgumentException("duplicate terminal id " + terminal.id());
            }
        }
    }

    /** The fleet bundled with the simulator: the five campus terminals and 20 bikes. */
    public static FleetConfig defaultFleet() {
        try (InputStream in = FleetConfig.class.getResourceAsStream(DEFAULT_FLEET)) {
            if (in == null) {
                throw new IllegalStateException(DEFAULT_FLEET + " is missing from the classpath");
            }
            return parse(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static FleetConfig load(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return parse(in);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the fleet file " + file, e);
        }
    }

    static FleetConfig parse(InputStream in) {
        try {
            return MAPPER.readValue(in, FleetConfig.class);
        } catch (JacksonException e) {
            String field = e.getPath().isEmpty() ? "" : " (" + e.getPathReference() + ")";
            throw new IllegalArgumentException("invalid fleet file: " + e.getOriginalMessage() + field, e);
        }
    }

    public FleetConfig withBikes(int count) {
        return new FleetConfig(bikePrefix, count, terminals);
    }

    public List<String> bikeIds() {
        return IntStream.rangeClosed(1, bikes)
            .mapToObj(n -> String.format(Locale.ROOT, "%s%04d", bikePrefix, n))
            .toList();
    }
}
