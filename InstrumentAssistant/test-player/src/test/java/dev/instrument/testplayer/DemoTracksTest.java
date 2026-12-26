package dev.instrument.testplayer;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class DemoTracksTest {
    @Test public void everyFixtureHasFullLengthQuietNonSilentPcm() {
        for (int index = 0; index < DemoTracks.TITLES.length; index++) {
            short[] audio = DemoTracks.audio(index);
            assertEquals(DemoTracks.RATE * 30, audio.length);
            int maximum = 0;
            for (short value : audio) maximum = Math.max(maximum, Math.abs((int) value));
            assertTrue("track " + index + " must be audible", maximum > 1000);
            assertTrue("track " + index + " must stay quiet", maximum < 5000);
            assertEquals(0, audio[0]);
        }
    }
    @Test public void fourTracksHaveDistinctArtworkAudioAndSixTimedLyricLines() {
        assertEquals("four tracks give both side covers at every queue position", 4,
                DemoTracks.TITLES.length);
        for (int i = 0; i < DemoTracks.TITLES.length; i++) {
            for (int j = i + 1; j < DemoTracks.TITLES.length; j++) {
                assertFalse("audio " + i + " and " + j + " must differ",
                        Arrays.equals(DemoTracks.audio(i), DemoTracks.audio(j)));
                assertNotEquals(DemoTracks.TITLES[i], DemoTracks.TITLES[j]);
            }
            assertEquals(6, DemoTracks.lyrics(i).split("\n").length);
            assertTrue(DemoTracks.lyrics(i).startsWith("[00:00.00]" + DemoTracks.TITLES[i]));
        }
        assertTrue(DemoTracks.lyrics(1).startsWith("[00:00.00]琥珀黄昏"));
    }
}
