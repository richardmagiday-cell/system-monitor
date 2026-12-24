package io.github.richardmagiday.sysmon.alerts;

import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Tracks each rule over time. A rule fires once its condition has held
 * continuously for the rule's duration (so a one-second spike doesn't trip
 * "cpu > 90% for 30s"), and resolves as soon as the condition stops holding.
 * Each change is reported once, as an {@link Event}.
 */
public final class AlertEngine {

    public enum State { FIRING, RESOLVED }

    public record Event(Instant at, Rule rule, State state, double value) {
    }

    private static final class Tracker {
        Instant since;
        boolean firing;
    }

    private final Map<Rule, Tracker> trackers = new LinkedHashMap<>();

    public AlertEngine(List<Rule> rules) {
        for (Rule r : rules) {
            trackers.put(r, new Tracker());
        }
    }

    public List<Event> evaluate(Snapshot snapshot) {
        List<Event> events = new ArrayList<>();
        Instant now = snapshot.at();
        for (var entry : trackers.entrySet()) {
            Rule rule = entry.getKey();
            Tracker t = entry.getValue();
            OptionalDouble value = rule.valueIn(snapshot);
            boolean breached = value.isPresent() && rule.breachedBy(value.getAsDouble());
            if (breached) {
                if (t.since == null) {
                    t.since = now;
                }
                if (!t.firing && Duration.between(t.since, now).compareTo(rule.holdFor()) >= 0) {
                    t.firing = true;
                    events.add(new Event(now, rule, State.FIRING, value.getAsDouble()));
                }
            } else {
                t.since = null;
                if (t.firing) {
                    t.firing = false;
                    events.add(new Event(now, rule, State.RESOLVED, value.orElse(Double.NaN)));
                }
            }
        }
        return events;
    }

    /** Rules currently firing, in the order they were given. */
    public List<Rule> firing() {
        return trackers.entrySet().stream().filter(e -> e.getValue().firing).map(Map.Entry::getKey).toList();
    }

    public List<Rule> rules() {
        return List.copyOf(trackers.keySet());
    }
}
