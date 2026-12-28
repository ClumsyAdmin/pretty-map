package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorldClockTest {

    private static final long SECOND = 1_000_000_000;

    private final LiveFeed feed = new LiveFeed();
    private final WorldClock clock = new WorldClock();
    private BlockingQueue<String> page;
    private long now = 5 * SECOND;

    @BeforeEach
    void openPage() {
        this.page = this.feed.open();
        heard(this.page);
    }

    private static List<String> heard(BlockingQueue<String> page) {
        List<String> heard = new ArrayList<>();
        page.drainTo(heard);
        return heard.stream().filter(message -> message.contains(":time")).map(message -> message.replaceAll("(?s).*(\\{.*}).*", "$1")).toList();
    }

    private void hear(long time) {
        this.clock.hear(time, this.now, this.feed);
        this.now += SECOND;
    }

    @Test
    void aClockThatRunsIsToldOnce() {
        for (int second = 0; second < 2400; second++) {
            hear((23_000 + second * 20) % 24_000);
        }
        Assertions.assertEquals(List.of("{\"time\":23000,\"runs\":true}"), heard(this.page), "also after midnight and over days");
    }

    @Test
    void whoeverComesLaterHearsTheTimeOfThen() {
        for (int second = 0; second < 100; second++) {
            hear(second * 20);
            if (second == 40) {
                Assertions.assertEquals(List.of("{\"time\":800,\"runs\":true}"), heard(this.feed.open()));
            }
        }
        Assertions.assertEquals(List.of("{\"time\":1980,\"runs\":true}"), heard(this.feed.open()));
    }

    @Test
    void jumpsAreToldAtOnce() {
        hear(14_000);
        hear(14_020);
        hear(0);
        hear(20);
        Assertions.assertEquals(List.of("{\"time\":14000,\"runs\":true}", "{\"time\":0,\"runs\":true}"), heard(this.page));
    }

    @Test
    void aClockThatStandsStillIsToldOnce() {
        for (int second = 0; second < 60; second++) {
            hear(6000);
        }
        Assertions.assertEquals(List.of("{\"time\":6000,\"runs\":true}", "{\"time\":6000,\"runs\":false}"), heard(this.page));
        hear(6020);
        Assertions.assertEquals(List.of("{\"time\":6020,\"runs\":true}"), heard(this.page));
    }

    @Test
    void aSlowServerIsFollowedNowAndThen() {
        for (int second = 0; second < 60; second++) {
            hear(second * 15);
        }
        int count = heard(this.page).size();
        Assertions.assertTrue(count > 1 && count < 5, count + " times in a minute");
    }
}
