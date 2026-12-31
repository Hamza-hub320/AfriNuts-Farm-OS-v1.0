package com.afrinuts.farmos.ui.finance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import org.junit.Test;
import java.time.LocalDate;

public class RecurringDraftEngineTest {
    private RecurringTemplateEntity monthly(String status, String lastDraft, String end) {
        RecurringTemplateEntity template = new RecurringTemplateEntity();
        template.id = "template-1";
        template.status = status;
        template.firstDueDate = "2027-01-31";
        template.nextDueDate = "2027-01-31";
        template.lastDraftDueDate = lastDraft;
        template.endDate = end;
        template.frequency = "Monthly";
        return template;
    }

    @Test public void dueDateUsesInitialAnchorThenMovesFromLastDraft() {
        assertEquals(LocalDate.parse("2027-01-31"), RecurringDraftEngine.dueDate(monthly("ACTIVE", "", ""), LocalDate.parse("2027-01-31")));
        assertEquals(LocalDate.parse("2027-02-28"), RecurringDraftEngine.dueDate(monthly("ACTIVE", "2027-01-31", ""), LocalDate.parse("2027-03-01")));
    }

    @Test public void pausedEndedFutureAndPastEndHaveNoObligation() {
        assertNull(RecurringDraftEngine.dueDate(monthly("PAUSED", "", ""), LocalDate.parse("2027-02-01")));
        assertNull(RecurringDraftEngine.dueDate(monthly("ENDED", "", ""), LocalDate.parse("2027-02-01")));
        assertNull(RecurringDraftEngine.dueDate(monthly("ACTIVE", "", "2027-01-30"), LocalDate.parse("2027-02-01")));
        assertNull(RecurringDraftEngine.dueDate(monthly("ACTIVE", "", ""), LocalDate.parse("2027-01-30")));
    }

    @Test public void draftIdIsStableForTemplateAndDueDate() {
        assertEquals("template-1_2027-01-31", RecurringDraftEngine.draftId("template-1", LocalDate.parse("2027-01-31")));
    }
}
