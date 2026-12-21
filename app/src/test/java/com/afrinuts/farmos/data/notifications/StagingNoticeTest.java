package com.afrinuts.farmos.data.notifications;

import org.junit.Test;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

public class StagingNoticeTest {
    private Map<String,String> notice(String bins) {
        Map<String,String> d=new HashMap<>();d.put("stagingBins",bins);return d;
    }
    @Test public void multiPartIsOrderedAndTotalsAreSummed() {
        List<StagingNotice.Bin> bins=StagingNotice.bins(notice(
            "[{\"code\":\"TEST-B-02\",\"partIndex\":2,\"totalParts\":2,\"bags\":3,\"kg\":240},"+
            "{\"code\":\"TEST-B-01\",\"partIndex\":1,\"totalParts\":2,\"bags\":7,\"kg\":560}]"));
        assertEquals("TEST-B-01",bins.get(0).code);
        assertEquals("Part 2 of 2",bins.get(1).part());
        assertEquals("10 bags · 800 kg",StagingNotice.total(bins));
    }
    @Test public void singlePartHasAccessibleDescription() {
        List<StagingNotice.Bin> bins=StagingNotice.bins(notice(
            "[{\"code\":\"TEST-S-01\",\"partIndex\":1,\"totalParts\":1,\"bags\":12,\"kg\":960}]"));
        assertEquals(1,bins.size());
        assertEquals("TEST-S-01, Part 1 of 1, 12 bags, 960 kg",bins.get(0).description());
    }
    @Test public void malformedOrMissingPayloadFallsBack() {
        assertTrue(StagingNotice.bins(notice(null)).isEmpty());
        assertTrue(StagingNotice.bins(notice("{")).isEmpty());
        assertTrue(StagingNotice.bins(notice("[{\"code\":\"TEST\"},null]")).isEmpty());
        assertTrue(StagingNotice.bins(notice("{}")).isEmpty());
    }
}
