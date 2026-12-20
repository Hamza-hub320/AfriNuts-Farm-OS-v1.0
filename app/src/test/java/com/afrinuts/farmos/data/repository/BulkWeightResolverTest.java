package com.afrinuts.farmos.data.repository;

import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class BulkWeightResolverTest {
    private StageRecordEntity stage(long updated, long date, double output) {
        StageRecordEntity s = new StageRecordEntity();
        s.setStage(9); s.setUpdatedAt(updated); s.setDate(date); s.setOutputWeightKg(output);
        return s;
    }

    @Test public void packedWinsOverIntake() {
        assertEquals(530, BulkWeightResolver.resolve(Arrays.asList(stage(1, 1, 530)), 0, 2000), 0);
    }
    @Test public void latestUpdatedThenDateWins() {
        assertEquals(530, BulkWeightResolver.resolve(Arrays.asList(stage(2, 2, 530),
                stage(1, 9, 600), stage(2, 1, 700)), 0, 2000), 0);
    }
    @Test public void zeroPackedFallsBackToKernelThenTrace() {
        assertEquals(530, BulkWeightResolver.resolve(Arrays.asList(stage(2, 2, 0)), 530, 2000), 0);
        assertEquals(2000, BulkWeightResolver.resolve(-1, 0, 2000), 0);
    }
    @Test public void rawAndKernelWeights() {
        assertEquals(530, BulkWeightResolver.resolve(0, 530, 2000), 0);
        assertEquals(2000, BulkWeightResolver.resolve(0, 0, 2000), 0);
    }
    @Test public void membershipTotalsFollowAddAndRemove() {
        Map<Long, Double> children = new LinkedHashMap<>();
        children.put(1L, BulkWeightResolver.resolve(530, 0, 2000));
        assertEquals(530, BulkWeightResolver.totals(children).weight, 0);
        children.put(2L, 2000.0);
        assertEquals(2530, BulkWeightResolver.totals(children).weight, 0);
        assertEquals(2, BulkWeightResolver.totals(children).count);
        children.remove(2L);
        assertEquals(530, BulkWeightResolver.totals(children).weight, 0);
        assertEquals(1, BulkWeightResolver.totals(children).count);
    }
    @Test public void recoveryMatchesPackedContributionAndRejectsAmbiguity() {
        Map<Long, Double> weights = new LinkedHashMap<>();
        weights.put(1L, BulkWeightResolver.resolve(530, 0, 2000));
        weights.put(2L, 2000.0);
        assertEquals(Arrays.asList(1L), BulkWeightResolver.uniqueMatch(Arrays.asList(1L, 2L), weights, 1, 530));
        weights.put(3L, 530.0);
        assertNull(BulkWeightResolver.uniqueMatch(Arrays.asList(1L, 2L, 3L), weights, 1, 530));
    }
    @Test public void integrityComparisonUsesPackedTotal() {
        Map<Long, Double> children = new LinkedHashMap<>();
        children.put(1L, BulkWeightResolver.resolve(530, 0, 2000));
        double sum = BulkWeightResolver.totals(children).weight;
        assertEquals(530, sum, 0.0001);
        assertTrue(Math.abs(sum - 2000) > 0.0001);
    }
}
