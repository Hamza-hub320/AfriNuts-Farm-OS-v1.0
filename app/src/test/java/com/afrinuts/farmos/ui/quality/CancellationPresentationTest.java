package com.afrinuts.farmos.ui.quality;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CancellationPresentationTest {
    @Test public void formatsNameAndRole() {
        assertEquals("Hamza Sangare (Owner)",CancellationPresentation.actorLabel(" Hamza Sangare ","OWNER"));
        assertEquals("Owner",CancellationPresentation.actorLabel(null,"OWNER"));
        assertEquals("Unknown user",CancellationPresentation.actorLabel(null,null));
    }
}
