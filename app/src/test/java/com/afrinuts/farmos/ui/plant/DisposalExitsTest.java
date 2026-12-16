package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisposalExitsTest {
    @Test public void onlyStageNineDisposalTriggersExit() {
        StageRecordEntity stage = new StageRecordEntity();
        stage.setStage(9);
        stage.setCorrectionsJson("[{\"event\":\"QC_RECHECK\"}]");
        assertNull(DisposalExits.disposal(stage));
        stage.setCorrectionsJson("[{\"event\":\"DISPOSED\",\"method\":\"Destruction\"}]");
        assertEquals("Destruction", DisposalExits.disposal(stage).get("method").getAsString());
        stage.setStage(8);
        assertNull(DisposalExits.disposal(stage));
        stage.setStage(9);
        stage.setCorrectionsJson("invalid");
        assertNull(DisposalExits.disposal(stage));
    }

    @Test public void onlyOccupiedHeldBinsOfThisBatchAreSelected() {
        List<WarehouseLocationEntity> bins = Arrays.asList(
            new WarehouseLocationEntity("HELD-A-02-1", 1, "HELD", "A", "02", 1, 1500, "ANY", "full", 7L, 0, false),
            new WarehouseLocationEntity("HELD-A-01-1", 1, "HELD", "A", "01", 1, 1500, "ANY", "full", 7L, 0, false),
            new WarehouseLocationEntity("HELD-A-03-1", 1, "HELD", "A", "03", 1, 1500, "ANY", "available", null, 0, false),
            new WarehouseLocationEntity("FIN-A-01-1", 1, "FINISHED", "A", "01", 1, 1500, "ANY", "full", 7L, 0, false));
        List<WarehouseLocationEntity> held = DisposalExits.heldBins(bins, 7);
        assertEquals(2, held.size());
        assertEquals("HELD-A-01-1", held.get(0).getCode());
        assertTrue(DisposalExits.heldBins(bins, 8).isEmpty());
    }

    @Test public void disposalExitIsNotSaleDispatch() {
        WarehouseMoveEntity move = new WarehouseMoveEntity("m", 1, 7, "HELD-A-01-1", null,
                "Disposal exit · 1 of 2", "Operator", "A", 1, false);
        assertFalse(WarehouseLocationDisplay.dispatched(7, Arrays.asList(move)));
    }
}
