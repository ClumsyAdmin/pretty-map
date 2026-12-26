package com.minecraftcitiesnetwork.prettymap.web;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class LiveFeedTest {

    private final LiveFeed feed = new LiveFeed();

    /** Every message that a page has got, each as "kind data". */
    private static @NotNull List<String> heard(@NotNull BlockingQueue<String> page) {
        List<String> messages = new ArrayList<>();
        page.drainTo(messages);
        return messages.stream().map(text -> text.replace("event: ", "").replace("\ndata: ", " ").strip()).toList();
    }

    @Test
    void playersDoNotWaitWhileAChangeIsWritten() throws InterruptedException {
        BlockingQueue<String> page = this.feed.open();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch written = new CountDownLatch(1);
        Thread map = Thread.ofPlatform().start(() -> this.feed.sendChange(() -> {
            writing.countDown();
            try {
                written.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return "new";
        }, 7));
        writing.await();
        // Stands for the main thread
        Thread players = Thread.ofPlatform().start(() -> this.feed.sendMoves("moved", () -> "all"));
        boolean isThrough = players.join(Duration.ofSeconds(3));
        written.countDown();
        map.join();
        players.join(TimeUnit.SECONDS.toMillis(5));
        Assertions.assertTrue(isThrough, "waited for the change");
        Assertions.assertEquals(List.of("players []", "version 0", "moved moved", "change new"), heard(page));
    }

    @Test
    void aPageThatComesWhileAChangeIsWrittenHearsOfIt() {
        BlockingQueue<String> first = this.feed.open();
        List<BlockingQueue<String>> late = new ArrayList<>();
        this.feed.sendChange(() -> {
            late.add(this.feed.open());
            return "a";
        }, 7);
        this.feed.sendChange(() -> "b", 8);
        Assertions.assertEquals(List.of("players []", "version 0", "change a", "change b"), heard(first));
        Assertions.assertEquals(List.of("players []", "version 0", "change a", "change b"), heard(late.getFirst()));
        Assertions.assertEquals(List.of("players []", "version 8"), heard(this.feed.open()));
    }

    @Test
    void nothingIsWrittenWhenNobodyLooks() {
        this.feed.sendChange(() -> Assertions.fail("nobody asked for it"), 7);
        Assertions.assertEquals(List.of("players []", "version 7"), heard(this.feed.open()));
    }
}
