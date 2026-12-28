package com.minecraftcitiesnetwork.prettymap.players;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DoingTest {

    @Test
    void whoDoesNothingElseIsOnFoot() {
        Assertions.assertEquals(Doing.ON_FOOT, Doing.of(false, false, false));
    }

    @Test
    void eachIsRecognised() {
        Assertions.assertEquals(Doing.RIDING, Doing.of(true, false, false));
        Assertions.assertEquals(Doing.GLIDING, Doing.of(false, true, false));
        Assertions.assertEquals(Doing.FLYING, Doing.of(false, false, true));
    }

    @Test
    void aSeatComesFirstAsTheGameShowsItSo() {
        Assertions.assertEquals(Doing.RIDING, Doing.of(true, true, true));
        Assertions.assertEquals(Doing.GLIDING, Doing.of(false, true, true));
    }

    @Test
    void theNumbersAreThoseThatThePageKnows() {
        // poses.js has them in this order
        Assertions.assertEquals(List.of(Doing.ON_FOOT, Doing.FLYING, Doing.GLIDING, Doing.RIDING, Doing.UNTOLD),
                List.of(Doing.values()));
    }
}
