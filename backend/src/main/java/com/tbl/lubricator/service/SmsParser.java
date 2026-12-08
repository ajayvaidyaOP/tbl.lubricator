package com.tbl.lubricator.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the event messages the Genie Pro sends, for example "PUMP STATUS ON", "TRAIN PASSED", "TANK DOOR OPEN",
 * "CANOPY DOOR CLOSED", "PLC DOOR OPEN" and "TANK LEVEL LOW". Several messages joined in one text are read in order.
 */
@Component
public class SmsParser {
    public enum Kind { PUMP, TRAIN, DOOR_TANK, DOOR_CANOPY, DOOR_PLC, TANK_LOW }

    /** state is true for ON / OPEN, false for OFF / CLOSED, null when the event has no state */
    public record Event(Kind kind, Boolean state) {}

    private static final Pattern P = Pattern.compile(
            "PUMP\\s+STATUS\\s+(ON|OFF)|TRAIN\\s+PASSED|(TANK|CANOPY|PLC)\\s+DOOR\\s+(OPEN|CLOSED?)|TANK\\s+LEVEL\\s+(LOW)");

    public List<Event> parse(String text) {
        List<Event> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = P.matcher(text.toUpperCase(Locale.ROOT));
        while (m.find()) {
            if (m.group(1) != null) out.add(new Event(Kind.PUMP, m.group(1).equals("ON")));
            else if (m.group(2) != null) {
                Kind k = switch (m.group(2)) { case "TANK" -> Kind.DOOR_TANK; case "CANOPY" -> Kind.DOOR_CANOPY; default -> Kind.DOOR_PLC; };
                out.add(new Event(k, m.group(3).equals("OPEN")));
            } else if (m.group(4) != null) out.add(new Event(Kind.TANK_LOW, true));
            else out.add(new Event(Kind.TRAIN, null));
        }
        return out;
    }
}
