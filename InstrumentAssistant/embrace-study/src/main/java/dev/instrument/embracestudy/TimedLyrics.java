package dev.instrument.embracestudy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded ordinary LRC only. Highlight progress is not word-timed karaoke. */
final class TimedLyrics {
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");
    private final List<Line> lines = new ArrayList<>();
    private static final class Line {
        final long time;
        final String text;
        Line(long time, String text) { this.time = time; this.text = text; }
    }

    TimedLyrics(String input) {
        if (input == null) return;
        for (String raw : input.substring(0, Math.min(input.length(), 8192)).split("\\r?\\n")) {
            Matcher matcher = TIME.matcher(raw);
            List<Long> stamps = new ArrayList<>();
            int end = 0;
            while (matcher.find() && stamps.size() < 8) {
                int seconds = Integer.parseInt(matcher.group(2));
                if (seconds >= 60) continue;
                String fraction = matcher.group(3);
                int millis = fraction == null ? 0 : Integer.parseInt((fraction + "00").substring(0, 3));
                stamps.add(Integer.parseInt(matcher.group(1)) * 60000L + seconds * 1000L + millis);
                end = matcher.end();
            }
            String text = raw.substring(end).trim();
            text = text.substring(0, Math.min(256, text.length()));
            // A timestamp with no text is an interlude / placeholder (e.g. "[00:00.00]"): it must
            // not occupy a timed slot, otherwise the five-row window can land on blank rows while
            // the payload does contain lines, which used to leave the stage blank.
            if (text.isEmpty()) continue;
            for (long stamp : stamps) {
                if (lines.size() >= 128) break;
                lines.add(new Line(stamp, text));
            }
        }
        lines.sort(Comparator.comparingLong(line -> line.time));
    }

    boolean isEmpty() { return lines.isEmpty(); }

    int index(long position) {
        int current = -1;
        for (int i = 0; i < lines.size() && lines.get(i).time <= position; i++) current = i;
        return current;
    }

    String[] window(int index) {
        String[] result = new String[5];
        for (int row = 0; row < 5; row++) {
            int at = index + row - 2;
            if (at >= 0 && at < lines.size()) result[row] = lines.get(at).text;
        }
        return result;
    }

    float progress(int index, long position, long duration) {
        if (index < 0 || index >= lines.size()) return 0;
        long start = lines.get(index).time;
        long end = index + 1 < lines.size() ? lines.get(index + 1).time : duration;
        return end <= start ? 0 : Math.max(0, Math.min(1, (position - start) / (float) (end - start)));
    }
}
